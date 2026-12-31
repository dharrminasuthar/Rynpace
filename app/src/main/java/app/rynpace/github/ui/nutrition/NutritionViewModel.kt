package app.rynpace.github.ui.nutrition

import androidx.compose.runtime.setValue

import androidx.compose.runtime.getValue

import app.rynpace.github.data.NutritionTracking
import androidx.room.withTransaction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.rynpace.github.data.ActivityLevel
import app.rynpace.github.data.AdaptiveTdeeReport
import app.rynpace.github.data.BiologicalSex
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.FitnessGoal
import app.rynpace.github.data.*
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.CycleLogEntity
import app.rynpace.github.data.local.FastingSessionEntity
import app.rynpace.github.data.DeletedHabitSnapshot
import app.rynpace.github.ui.components.BoundedUndoQueue
import app.rynpace.github.ui.components.PendingUndoEntry
import app.rynpace.github.data.local.FavoriteFoodEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.FoodServingType
import app.rynpace.github.data.local.isCalorieOnly
import app.rynpace.github.data.local.GroceryItemEntity
import app.rynpace.github.data.local.HydrationLogEntity
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.local.SavedRecipeEntity
import app.rynpace.github.data.local.ScannedProductHistoryEntity
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.data.preferences.WeightUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

import app.rynpace.github.data.CopyFoodBatchResult
import app.rynpace.github.data.CopyFoodPreview
import app.rynpace.github.data.network.BarcodeLookupException
import app.rynpace.github.data.network.BarcodeLookupFailureReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

data class PendingFoodDeletion(
    val token: Long,
    val entry: FoodLogEntity,
    val expiresAtEpochMs: Long,
    val expiresAtMonotonicMs: Long = expiresAtEpochMs
)

sealed interface BarcodeLookupState {
    data object Idle : BarcodeLookupState
    data class Loading(val barcode: String) : BarcodeLookupState
    data class Found(
        val product: ScannedFoodProduct,
        val alternatives: List<ScannedFoodProduct> = emptyList(),
        val loadingAlternatives: Boolean = false
    ) : BarcodeLookupState
    data class Error(
        val barcode: String,
        val message: String,
        val reason: BarcodeLookupFailureReason = BarcodeLookupFailureReason.OFFLINE_OR_NETWORK
    ) : BarcodeLookupState
}

sealed interface FoodSearchState {
    data object Idle : FoodSearchState
    data object Loading : FoodSearchState
    data class Results(val query: String, val items: List<ScannedFoodProduct>) : FoodSearchState
    data class Error(val message: String) : FoodSearchState
}

data class MicronutrientTotals(
    val fiberG: Double = 0.0,
    val sugarG: Double = 0.0,
    val satFatG: Double = 0.0,
    val sodiumMg: Double = 0.0,
    val vitaminAMcg: Double = 0.0,
    val vitaminCMg: Double = 0.0,
    val vitaminDMcg: Double = 0.0,
    val vitaminB12Mcg: Double = 0.0,
    val calciumMg: Double = 0.0,
    val ironMg: Double = 0.0,
    val potassiumMg: Double = 0.0,
    val magnesiumMg: Double = 0.0,
    val zincMg: Double = 0.0
)

data class NutritionUiState(
    val dateKey: String = CoreMetricDomain.todayDateKey(),
    val profile: NutritionProfileEntity = NutritionProfileEntity(),
    val hasConfiguredTargets: Boolean = false,
    val foodLogs: List<FoodLogEntity> = emptyList(),
    val hydrationLogs: List<HydrationLogEntity> = emptyList(),
    val consumedCalories: Int = 0,
    val exerciseCaloriesBurned: Int = 0,
    val loggingStreakDays: Int = 0,
    val consumedProteinG: Double = 0.0,
    val consumedCarbsG: Double = 0.0,
    val consumedFatG: Double = 0.0,
    val micros: MicronutrientTotals = MicronutrientTotals(),
    val totalWaterMl: Int = 0,
    val scanHistory: List<ScannedProductHistoryEntity> = emptyList(),
    val savedRecipes: List<SavedRecipeEntity> = emptyList(),
    val trained: Boolean = false,
    val activeFasting: FastingSessionEntity? = null
) {
    val netCaloriesRemaining: Int
        get() = profile.calorieTarget - consumedCalories + exerciseCaloriesBurned

    fun foodsForSlot(slot: MealSlot): List<FoodLogEntity> =
        foodLogs.filter { it.mealSlot.equals(slot.key, ignoreCase = true) }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NutritionViewModel(
    private val repository: CoreMetricRepository,
    private val prefsRepo: UserPreferencesRepository? = null,
    private val searchFoodsFetcher: suspend (String) -> Result<List<ScannedFoodProduct>> = { repository.searchFoods(it) },
    private val barcodeLookupFetcher: suspend (String) -> Result<ScannedFoodProduct> = { repository.lookupBarcode(it) },
    private val alternativesFetcher: suspend (ScannedFoodProduct) -> List<ScannedFoodProduct> = { repository.fetchHealthierAlternatives(it) },
    private val wallClockNowMs: () -> Long = { System.currentTimeMillis() },
    private val monotonicNowMs: () -> Long = { System.nanoTime() / 1_000_000L }
) : ViewModel() {

    private val tracking = NutritionTracking(repository, repository)
    private var lastKnownTodayKey: String = CoreMetricDomain.todayDateKey()
    private val _todayKeyFlow = MutableStateFlow(lastKnownTodayKey)
    private val _selectedDateKey = MutableStateFlow(lastKnownTodayKey)

    private var searchJob: Job? = null
    private var searchGeneration: Long = 0L
    private var barcodeLookupJob: Job? = null
    private var alternativesJob: Job? = null
    private var barcodeGeneration: Long = 0L

    fun refreshDateIfChanged() {
        val liveToday = CoreMetricDomain.todayDateKey()
        if (liveToday != lastKnownTodayKey) {
            if (_selectedDateKey.value == lastKnownTodayKey) {
                _selectedDateKey.value = liveToday
            }
            lastKnownTodayKey = liveToday
            _todayKeyFlow.value = liveToday
        }
    }

    private val _barcodeState = MutableStateFlow<BarcodeLookupState>(BarcodeLookupState.Idle)
    val barcodeState: StateFlow<BarcodeLookupState> = _barcodeState.asStateFlow()

    private val _searchState = MutableStateFlow<FoodSearchState>(FoodSearchState.Idle)
    val searchState: StateFlow<FoodSearchState> = _searchState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    sealed class NutritionAuxiliaryUndo {
        data class SupplementHabit(val snapshot: DeletedHabitSnapshot) : NutritionAuxiliaryUndo()
        data class GroceryItem(val item: GroceryItemEntity) : NutritionAuxiliaryUndo()
        data class ClearedGroceries(val items: List<GroceryItemEntity>) : NutritionAuxiliaryUndo()
    }

    private val auxiliaryUndoQueue = BoundedUndoQueue<NutritionAuxiliaryUndo>(
        scope = viewModelScope,
        windowMs = BoundedUndoQueue.DEFAULT_UNDO_WINDOW_MS,
        wallClockNowMs = wallClockNowMs,
        monotonicNowMs = monotonicNowMs
    )
    val pendingAuxiliaryDeletions: StateFlow<List<PendingUndoEntry<NutritionAuxiliaryUndo>>> =
        auxiliaryUndoQueue.entries

    // #9 Copy-day duplicate prevention, single-flight lock & batch undo
    private val copyInFlight = AtomicBoolean(false)
    private val _isCopyingMeals = MutableStateFlow(false)
    val isCopyingMeals: StateFlow<Boolean> = _isCopyingMeals.asStateFlow()

    private val _pendingCopyPreview = MutableStateFlow<CopyFoodPreview?>(null)
    val pendingCopyPreview: StateFlow<CopyFoodPreview?> = _pendingCopyPreview.asStateFlow()

    private val _lastCopyBatch = MutableStateFlow<CopyFoodBatchResult?>(null)
    val lastCopyBatch: StateFlow<CopyFoodBatchResult?> = _lastCopyBatch.asStateFlow()

    // #10 Bounded undo stack for deleted food entries
    private val deleteUndoMutex = Mutex()
    private var deleteUndoTokenSeq = 0L
    private val deleteExpiryJobs = mutableMapOf<Long, Job>()
    var deleteUndoWindowMs: Long = 8_000L

    private val _pendingDeletedFoods = MutableStateFlow<List<PendingFoodDeletion>>(emptyList())
    val pendingDeletedFoods: StateFlow<List<PendingFoodDeletion>> = _pendingDeletedFoods.asStateFlow()

    val activeUndoDeletion: StateFlow<PendingFoodDeletion?> = _pendingDeletedFoods
        .map { it.lastOrNull() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    val groceryItems: StateFlow<List<GroceryItemEntity>> = repository.observeGroceryItems()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val recentFoods = repository.database.nutritionDao().observeRecentFoods()
        .map { rows -> rows.distinctBy { it.name.trim().lowercase() }.take(12) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun applyUnifiedPlan(
        plan: app.rynpace.github.data.GeneratedUnifiedPlan,
        appliedMessage: String
    ) {
        viewModelScope.launch {
            app.rynpace.github.data.UnifiedPlanBuilder.applyToApp(
                repository = repository,
                preferencesRepository = prefsRepo,
                plan = plan
            )
            _statusMessage.value = appliedMessage
        }
    }

    fun repeatFood(food: FoodLogEntity, day: String, slot: MealSlot) {
        val copy = food.copy(id = 0L, dateKey = day, mealSlot = slot.key, createdAtEpochMs = System.currentTimeMillis())
        viewModelScope.launch {
            repository.addFoodLog(copy)
            _statusMessage.value = "Logged ${food.name} to ${slot.label}."
        }
    }

    val favoriteFoods: StateFlow<List<FavoriteFoodEntity>> = repository.observeFavoriteFoods()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val supplements: StateFlow<List<SupplementHabitStatus>> = combine(
        _selectedDateKey,
        repository.observeHabits(),
        repository.observeAllHabitCompletions(),
        prefsRepo?.preferencesFlow?.map { it.streakPauseUntilDateKey to it.streakPauseWindows }
            ?: flowOf("" to emptyList())
    ) { dateKey, habits, allCompletions, (pauseUntil, pauseWindows) ->
        val byHabit = allCompletions.groupBy { it.habitId }
        habits
            .filter { it.category.equals("Supplement", ignoreCase = true) }
            .map { habit ->
                val dates = byHabit[habit.id]?.map { it.dateKey }?.toSet().orEmpty()
                SupplementHabitStatus(
                    habit = habit,
                    completedToday = dateKey in dates,
                    streakDays = CoreMetricDomain.computeConsecutiveStreak(
                        loggedDates = dates,
                        anchorDateKey = dateKey,
                        pauseUntilDateKey = pauseUntil,
                        pauseWindows = pauseWindows
                    )
                )
            }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val cycleLogs: StateFlow<List<CycleLogEntity>> = repository.observeCycleLogs()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val adaptiveTdee: StateFlow<AdaptiveTdeeReport> = _todayKeyFlow.flatMapLatest { todayKey ->
        combine(
            repository.observeNutritionProfile(),
            repository.observeFoodWindow(todayKey, 14),
            repository.observeBiometrics(),
            prefsRepo?.preferencesFlow?.map { it.weightUnit } ?: flowOf(WeightUnit.KG)
        ) { profile, foods, biometrics, weightUnit ->
            UnifiedFitnessIntelligence.computeAdaptiveTdee(
                profile = profile,
                allFoodLogs = foods,
                biometrics = biometrics,
                todayKey = todayKey,
                weightUnit = weightUnit
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UnifiedFitnessIntelligence.computeAdaptiveTdee(
            profile = NutritionProfileEntity(),
            allFoodLogs = emptyList(),
            biometrics = emptyList()
        )
    )

    val recentFoodLogs56d: StateFlow<List<FoodLogEntity>> = _todayKeyFlow.flatMapLatest { todayKey ->
        repository.observeFoodWindow(todayKey, 56)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // Discard all four observations together on a day change. No old totals under a new date.
    private val dailyCoreFlow = _selectedDateKey.flatMapLatest { day ->
        combine(
            repository.observeConfiguredNutritionProfile(),
            repository.observeFoodLogsForDate(day),
            repository.observeHydrationForDate(day),
            repository.observeExerciseCaloriesForDate(day),
            repository.observeTrainingOnDate(day)
        ) { profile, foods, hydration, exercise, trained ->
            DailyCoreTuple(day, profile ?: NutritionProfileEntity(), profile != null, foods, hydration, exercise, trained)
        }
    }

    private val extrasFlow = _todayKeyFlow.flatMapLatest { todayKey ->
        combine(
            repository.observeLoggingStreakDays(anchorDateKey = todayKey),
            repository.observeScanHistory(),
            repository.observeSavedRecipes(),
            repository.observeActiveFasting()
        ) { streak, scanHistory, recipes, activeFasting ->
            ExtrasTuple(streak, scanHistory, recipes, activeFasting)
        }
    }

    val diaryDates = repository.observeDiaryDates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val uiState: StateFlow<NutritionUiState> = combine(dailyCoreFlow, extrasFlow) { core, extras ->
        val foods = core.foods
        NutritionUiState(
            dateKey = core.dateKey,
            trained = core.trained,
            profile = core.profile,
            hasConfiguredTargets = core.hasConfiguredTargets,
            foodLogs = foods,
            hydrationLogs = core.hydration,
            consumedCalories = foods.sumOf { it.calories }.roundToInt(),
            exerciseCaloriesBurned = core.exerciseBurn,
            loggingStreakDays = extras.streak,
            consumedProteinG = foods.sumOf { it.proteinG },
            consumedCarbsG = foods.sumOf { it.carbsG },
            consumedFatG = foods.sumOf { it.fatG },
            micros = MicronutrientTotals(
                fiberG = foods.sumOf { it.fiberG },
                sugarG = foods.sumOf { it.sugarG },
                satFatG = foods.sumOf { it.satFatG },
                sodiumMg = foods.sumOf { it.sodiumMg },
                vitaminAMcg = foods.sumOf { it.vitaminAMcg },
                vitaminCMg = foods.sumOf { it.vitaminCMg },
                vitaminDMcg = foods.sumOf { it.vitaminDMcg },
                vitaminB12Mcg = foods.sumOf { it.vitaminB12Mcg },
                calciumMg = foods.sumOf { it.calciumMg },
                ironMg = foods.sumOf { it.ironMg },
                potassiumMg = foods.sumOf { it.potassiumMg },
                magnesiumMg = foods.sumOf { it.magnesiumMg },
                zincMg = foods.sumOf { it.zincMg }
            ),
            totalWaterMl = core.hydration.sumOf { it.amountMl },
            scanHistory = extras.scanHistory,
            savedRecipes = extras.recipes,
            activeFasting = extras.activeFasting
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = NutritionUiState()
    )

    private data class DailyCoreTuple(
        val dateKey: String,
        val profile: NutritionProfileEntity,
        val hasConfiguredTargets: Boolean,
        val foods: List<FoodLogEntity>,
        val hydration: List<HydrationLogEntity>,
        val exerciseBurn: Int,
        val trained: Boolean
    )

    private data class ExtrasTuple(
        val streak: Int,
        val scanHistory: List<ScannedProductHistoryEntity>,
        val recipes: List<SavedRecipeEntity>,
        val activeFasting: FastingSessionEntity?
    )

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }

    fun shiftDate(deltaDays: Int) {
        _selectedDateKey.value = CoreMetricDomain.shiftDateKey(_selectedDateKey.value, deltaDays)
    }

    fun selectDate(dateKey: String) {
        _selectedDateKey.value = dateKey
    }

    fun resetToToday() {
        _selectedDateKey.value = CoreMetricDomain.todayDateKey()
    }

    fun logFood(
        mealSlot: MealSlot,
        name: String,
        brand: String = "",
        barcode: String? = null,
        servingGrams: Double,
        calories: Double,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
        fiberG: Double = 0.0,
        sugarG: Double = 0.0,
        satFatG: Double = 0.0,
        sodiumMg: Double = 0.0,
        vitaminAMcg: Double = 0.0,
        vitaminCMg: Double = 0.0,
        vitaminDMcg: Double = 0.0,
        vitaminB12Mcg: Double = 0.0,
        calciumMg: Double = 0.0,
        ironMg: Double = 0.0,
        potassiumMg: Double = 0.0,
        magnesiumMg: Double = 0.0,
        zincMg: Double = 0.0,
        healthScore: Int? = null,
        imageUrl: String? = null,
        servingType: String = FoodServingType.MEASURED_GRAMS,
        labelSource: String? = null,
        missingFields: String? = null,
        dateKey: String = _selectedDateKey.value
    ) {
        if (name.isBlank()) {
            _statusMessage.value = "Please enter a food name."
            return
        }
        val normalizedServingType = if (servingType.equals(FoodServingType.CALORIE_ONLY, ignoreCase = true)) {
            FoodServingType.CALORIE_ONLY
        } else {
            FoodServingType.MEASURED_GRAMS
        }
        val resolvedServingGrams = if (normalizedServingType == FoodServingType.CALORIE_ONLY) {
            0.0
        } else {
            servingGrams.coerceAtLeast(0.01)
        }
        viewModelScope.launch {
            repository.addFoodLog(
                FoodLogEntity(
                    dateKey = dateKey,
                    mealSlot = mealSlot.key,
                    name = name.trim(),
                    brand = brand.trim(),
                    barcode = barcode,
                    servingGrams = resolvedServingGrams,
                    calories = calories.coerceAtLeast(0.0),
                    proteinG = proteinG.coerceAtLeast(0.0),
                    carbsG = carbsG.coerceAtLeast(0.0),
                    fatG = fatG.coerceAtLeast(0.0),
                    fiberG = fiberG.coerceAtLeast(0.0),
                    sugarG = sugarG.coerceAtLeast(0.0),
                    satFatG = satFatG.coerceAtLeast(0.0),
                    sodiumMg = sodiumMg.coerceAtLeast(0.0),
                    vitaminAMcg = vitaminAMcg.coerceAtLeast(0.0),
                    vitaminCMg = vitaminCMg.coerceAtLeast(0.0),
                    vitaminDMcg = vitaminDMcg.coerceAtLeast(0.0),
                    vitaminB12Mcg = vitaminB12Mcg.coerceAtLeast(0.0),
                    calciumMg = calciumMg.coerceAtLeast(0.0),
                    ironMg = ironMg.coerceAtLeast(0.0),
                    potassiumMg = potassiumMg.coerceAtLeast(0.0),
                    magnesiumMg = magnesiumMg.coerceAtLeast(0.0),
                    zincMg = zincMg.coerceAtLeast(0.0),
                    healthScore = healthScore,
                    imageUrl = imageUrl,
                    labelSource = labelSource, missingFields = missingFields,
                    servingType = normalizedServingType
                )
            )
            _statusMessage.value = "Logged ${name.trim()} to ${mealSlot.label}."
        }
    }

    fun logScannedProduct(
        mealSlot: MealSlot,
        product: ScannedFoodProduct,
        servingGrams: Double,
        overrideKcalPer100g: Double? = null,
        overrideProteinPer100g: Double? = null,
        overrideCarbsPer100g: Double? = null,
        overrideFatPer100g: Double? = null
    ) {
        if (!servingGrams.isFinite() || servingGrams <= 0) {
            _statusMessage.value = if (product.volumeBasis) {
                "Check the serving volume in ml before logging."
            } else {
                "Check the weight in grams before logging."
            }
            return
        }
        val factor = servingGrams.coerceAtLeast(0.01) / 100.0
        val resolvedKcal = (overrideKcalPer100g ?: product.measuredKcalPer100g)
            ?.takeIf { it.isFinite() && it >= 0.0 }
        val resolvedProtein = (overrideProteinPer100g ?: product.measuredProteinPer100g)
            ?.takeIf { it.isFinite() && it >= 0.0 }
        val resolvedCarbs = (overrideCarbsPer100g ?: product.measuredCarbsPer100g)
            ?.takeIf { it.isFinite() && it >= 0.0 }
        val resolvedFat = (overrideFatPer100g ?: product.measuredFatPer100g)
            ?.takeIf { it.isFinite() && it >= 0.0 }

        val missingCoreLabels = buildList {
            if (resolvedKcal == null) add("calories")
            if (resolvedProtein == null) add("protein")
            if (resolvedCarbs == null) add("carbs")
            if (resolvedFat == null) add("fat")
        }
        if (missingCoreLabels.isNotEmpty()) {
            _statusMessage.value = "Missing nutrition values (${missingCoreLabels.joinToString(", ")}) for ${product.name.trim()}. Enter values per 100g before logging (use 0 for zero)."
            return
        }
        val confirmedKcal = resolvedKcal!!
        val confirmedProtein = resolvedProtein!!
        val confirmedCarbs = resolvedCarbs!!
        val confirmedFat = resolvedFat!!

        logFood(
            mealSlot = mealSlot,
            name = product.name,
            brand = product.brand,
            barcode = product.barcode.takeIf { it.isNotBlank() },
            labelSource = if (product.personalVersion > 0) "Personal label v${product.personalVersion} · ${product.labelDate}" else "Open Food Facts",
            missingFields = (product.missingMicros + setOfNotNull(
                if (product.measuredSugarPer100g == null) "sugar" else null,
                if (product.measuredFiberPer100g == null) "fiber" else null,
                if (product.measuredSodiumMgPer100g == null) "sodium" else null,
                if (product.measuredSatFatPer100g == null) "satFat" else null
            )).sorted().joinToString(","),
            servingGrams = servingGrams,
            calories = confirmedKcal * factor,
            proteinG = confirmedProtein * factor,
            carbsG = confirmedCarbs * factor,
            fatG = confirmedFat * factor,
            fiberG = (product.measuredFiberPer100g ?: 0.0) * factor,
            sugarG = (product.measuredSugarPer100g ?: 0.0) * factor,
            satFatG = (product.measuredSatFatPer100g ?: 0.0) * factor,
            sodiumMg = (product.measuredSodiumMgPer100g ?: 0.0) * factor,
            vitaminAMcg = product.vitaminAMcgPer100g * factor,
            vitaminCMg = product.vitaminCMgPer100g * factor,
            vitaminDMcg = product.vitaminDMcgPer100g * factor,
            vitaminB12Mcg = product.vitaminB12McgPer100g * factor,
            calciumMg = product.calciumMgPer100g * factor,
            ironMg = product.ironMgPer100g * factor,
            potassiumMg = product.potassiumMgPer100g * factor,
            magnesiumMg = product.magnesiumMgPer100g * factor,
            zincMg = product.zincMgPer100g * factor,
            healthScore = if (product.hasSufficientRatingData) product.healthScore else null,
            imageUrl = product.imageUrl
        )
    }

    fun deleteFood(id: Long) {
        viewModelScope.launch {
            deleteFoodSuspend(id)
        }
    }

    private fun isPendingDeletionExpired(
        item: PendingFoodDeletion,
        nowWallMs: Long = wallClockNowMs(),
        nowMonoMs: Long = monotonicNowMs()
    ): Boolean {
        return nowMonoMs >= item.expiresAtMonotonicMs || nowWallMs >= item.expiresAtEpochMs
    }

    private fun pruneExpiredPendingDeletionsLocked(
        nowWallMs: Long = wallClockNowMs(),
        nowMonoMs: Long = monotonicNowMs()
    ) {
        val (expired, active) = _pendingDeletedFoods.value.partition {
            isPendingDeletionExpired(it, nowWallMs = nowWallMs, nowMonoMs = nowMonoMs)
        }
        if (expired.isNotEmpty()) {
            expired.forEach { deleteExpiryJobs.remove(it.token)?.cancel() }
            _pendingDeletedFoods.value = active
        }
    }

    suspend fun deleteFoodSuspend(id: Long): PendingFoodDeletion? {
        return deleteUndoMutex.withLock {
            pruneExpiredPendingDeletionsLocked()
            val deletedEntry = try {
                repository.takeAndDeleteFoodLog(id)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                _statusMessage.value = "Could not delete entry (${err.localizedMessage ?: "storage error"})."
                return@withLock null
            } ?: return@withLock null

            val windowMs = deleteUndoWindowMs.coerceAtLeast(1L)
            val nowWallMs = wallClockNowMs()
            val nowMonoMs = monotonicNowMs()
            val token = ++deleteUndoTokenSeq
            val item = PendingFoodDeletion(
                token = token,
                entry = deletedEntry,
                expiresAtEpochMs = nowWallMs + windowMs,
                expiresAtMonotonicMs = nowMonoMs + windowMs
            )
            val nextList = _pendingDeletedFoods.value + item
            if (nextList.size > 5) {
                val evicted = nextList.dropLast(5)
                evicted.forEach { deleteExpiryJobs.remove(it.token)?.cancel() }
            }
            _pendingDeletedFoods.value = nextList.takeLast(5)
            val expiryJob = viewModelScope.launch {
                delay(windowMs)
                expirePendingFoodDeletion(token)
            }
            deleteExpiryJobs[token] = expiryJob
            item
        }
    }

    private suspend fun expirePendingFoodDeletion(token: Long) {
        deleteUndoMutex.withLock {
            deleteExpiryJobs.remove(token)
            _pendingDeletedFoods.value = _pendingDeletedFoods.value.filterNot { it.token == token }
        }
    }

    fun dismissFoodDeletionUndo(token: Long? = null) {
        viewModelScope.launch {
            deleteUndoMutex.withLock {
                val targetToken = token ?: _pendingDeletedFoods.value.lastOrNull()?.token ?: return@withLock
                deleteExpiryJobs.remove(targetToken)?.cancel()
                _pendingDeletedFoods.value = _pendingDeletedFoods.value.filterNot { it.token == targetToken }
            }
        }
    }

    fun undoFoodDeletion(token: Long? = null) {
        viewModelScope.launch {
            undoFoodDeletionSuspend(token)
        }
    }

    suspend fun undoFoodDeletionSuspend(token: Long? = null): Boolean {
        return deleteUndoMutex.withLock {
            val nowWallMs = wallClockNowMs()
            val nowMonoMs = monotonicNowMs()
            val target = if (token != null) {
                _pendingDeletedFoods.value.firstOrNull { it.token == token }
            } else {
                _pendingDeletedFoods.value.lastOrNull()
            }

            // Always prune expired tokens first; reject expired target even if delayed cleanup timer has not fired (#10).
            if (target == null) {
                pruneExpiredPendingDeletionsLocked(nowWallMs = nowWallMs, nowMonoMs = nowMonoMs)
                return@withLock false
            }
            if (isPendingDeletionExpired(target, nowWallMs = nowWallMs, nowMonoMs = nowMonoMs)) {
                deleteExpiryJobs.remove(target.token)?.cancel()
                _pendingDeletedFoods.value = _pendingDeletedFoods.value.filterNot { it.token == target.token }
                pruneExpiredPendingDeletionsLocked(nowWallMs = nowWallMs, nowMonoMs = nowMonoMs)
                _statusMessage.value = "Undo window expired for ${target.entry.name}."
                return@withLock false
            }

            deleteExpiryJobs.remove(target.token)?.cancel()
            _pendingDeletedFoods.value = _pendingDeletedFoods.value.filterNot { it.token == target.token }

            try {
                repository.database.nutritionDao().restoreDeletedFood(target.entry)
                _statusMessage.value = "Restored ${target.entry.name}."
                true
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                _statusMessage.value = "Could not restore ${target.entry.name} (${err.localizedMessage ?: "storage error"})."
                false
            }
        }
    }

    fun updateFoodServing(food: FoodLogEntity, newServingGrams: Double) {
        if (!newServingGrams.isFinite()) return
        val safeGrams = newServingGrams.coerceIn(0.01, 5000.0)
        val updated = if (food.isCalorieOnly) {
            // Assigning a measured weight to a calorie-only entry converts it to MEASURED_GRAMS
            // while preserving its entered calorie & macro totals without multiplying by grams.
            food.copy(
                servingType = FoodServingType.MEASURED_GRAMS,
                servingGrams = safeGrams
            )
        } else {
            food.scaledBy(safeGrams / food.servingGrams).copy(servingGrams = safeGrams)
        }
        commitFoodEdit(listOf(food), listOf(updated))
    }

    /**
     * Audit 40: Direct editor for calorie-only Quick Add entries.
     * Edits calories and macros directly without inventing a synthetic serving weight;
     * optionally converts the entry to [FoodServingType.MEASURED_GRAMS] when the user
     * explicitly enters a measured weight.
     */
    fun updateCalorieOnlyFood(
        food: FoodLogEntity,
        calories: Double,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
        assignedWeightGrams: Double? = null,
        missing: String? = food.missingFields
    ) {
        val safeKcal = calories.coerceIn(0.0, 50_000.0)
        val safePro = proteinG.coerceIn(0.0, 5_000.0)
        val safeCarbs = carbsG.coerceIn(0.0, 5_000.0)
        val safeFat = fatG.coerceIn(0.0, 5_000.0)
        val validAssignedGrams = assignedWeightGrams?.takeIf { it.isFinite() && it >= 1.0 }?.coerceIn(1.0, 5000.0)
        val updated = if (validAssignedGrams != null) {
            food.copy(
                servingType = FoodServingType.MEASURED_GRAMS,
                servingGrams = validAssignedGrams,
                calories = safeKcal,
                proteinG = safePro,
                carbsG = safeCarbs,
                fatG = safeFat
            )
        } else {
            food.copy(
                servingType = FoodServingType.CALORIE_ONLY,
                servingGrams = 0.0,
                calories = safeKcal,
                proteinG = safePro,
                carbsG = safeCarbs,
                fatG = safeFat
            )
        }
        commitFoodEdit(listOf(food), listOf(updated.copy(missingFields = missing)))
    }

    internal fun destination(date: String) = repository.observeFoodLogsForDate(date)
    internal var aiSlot: MealSlot = MealSlot.LUNCH
    internal val fuel = FuelStore(repository.database)
    internal val fuelRecords = fuel.records.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    internal val comparing = MutableStateFlow<PackageLabel?>(null)
    internal val foodChanges = MutableStateFlow<List<FoodChange>>(emptyList())
    private val editLock = Mutex()

    internal fun changeFuel(block: suspend FuelStore.() -> Unit) {
        viewModelScope.launch {
            try {
                fuel.block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _statusMessage.value = "Could not save. Check for newer changes and try again."
            }
        }
    }

    internal fun commitFoodEdit(before: List<FoodLogEntity>, after: List<FoodLogEntity>, whole: Boolean = false) {
        changeFuel {
            editLock.withLock {
                val change = edit(before, after, whole)
                foodChanges.value = (foodChanges.value + change).takeLast(10)
            }
        }
    }

    internal fun undoFoodEdit(expected: FoodChange) {
        changeFuel {
            editLock.withLock {
                if (foodChanges.value.lastOrNull() != expected) return@withLock
                if (!reverse(expected)) _statusMessage.value = "Entry changed since this edit. Kept the newer version."
                foodChanges.value = foodChanges.value.dropLast(1)
            }
        }
    }

    fun copyYesterdayAll() {
        val targetDate = _selectedDateKey.value
        val yesterdayDate = CoreMetricDomain.shiftDateKey(targetDate, -1)
        requestCopyFromDate(fromDateKey = yesterdayDate, toDateKey = targetDate, mealSlot = null)
    }

    fun copyYesterdaySlot(slot: MealSlot) {
        val targetDate = _selectedDateKey.value
        val yesterdayDate = CoreMetricDomain.shiftDateKey(targetDate, -1)
        requestCopyFromDate(fromDateKey = yesterdayDate, toDateKey = targetDate, mealSlot = slot.key)
    }

    fun requestCopyFromDate(fromDateKey: String, toDateKey: String, mealSlot: String? = null) {
        if (!copyInFlight.compareAndSet(false, true)) return
        _isCopyingMeals.value = true
        viewModelScope.launch {
            try {
                requestCopyFromDateInternal(fromDateKey, toDateKey, mealSlot, review = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _statusMessage.value = "Nothing copied. Check both days and try again."
            } finally {
                copyInFlight.set(false)
                _isCopyingMeals.value = false
            }
        }
    }

    suspend fun requestCopyFromDateSuspend(
        fromDateKey: String,
        toDateKey: String,
        mealSlot: String? = null
    ): CopyFoodBatchResult? {
        if (!copyInFlight.compareAndSet(false, true)) return null
        _isCopyingMeals.value = true
        return try {
            requestCopyFromDateInternal(fromDateKey, toDateKey, mealSlot)
        } finally {
            copyInFlight.set(false)
            _isCopyingMeals.value = false
        }
    }

    private suspend fun requestCopyFromDateInternal(
        fromDateKey: String,
        toDateKey: String,
        mealSlot: String? = null,
        review: Boolean = false
    ): CopyFoodBatchResult? {
        val todayKey = _todayKeyFlow.value
        val preview = repository.previewCopyFoodsFromDate(fromDateKey, toDateKey, mealSlot)
        if (preview.sourceItems.isEmpty()) {
            _statusMessage.value = NutritionCopyDateHelper.emptySourceMessage(
                fromDateKey = fromDateKey,
                toDateKey = toDateKey,
                mealSlot = mealSlot,
                todayDateKey = todayKey
            )
            return null
        }
        if (review || preview.overlappingItems.isNotEmpty()) {
            _pendingCopyPreview.value = preview
            return null
        }
        val batch = repository.copyFoodsFromDateTracked(
            fromDateKey = fromDateKey,
            toDateKey = toDateKey,
            mealSlot = mealSlot,
            includeOverlapping = false, expected = preview
        )
        if (batch.insertedIds.isNotEmpty()) {
            _lastCopyBatch.value = batch
            _statusMessage.value = NutritionCopyDateHelper.copiedSuccessMessage(
                fromDateKey = fromDateKey,
                toDateKey = toDateKey,
                mealSlot = mealSlot,
                insertedCount = batch.insertedIds.size,
                todayDateKey = todayKey
            )
        }
        return batch
    }

    fun confirmPendingCopy(includeOverlapping: Boolean) {
        val preview = _pendingCopyPreview.value ?: return
        if (!copyInFlight.compareAndSet(false, true)) return
        _isCopyingMeals.value = true
        _pendingCopyPreview.value = null
        viewModelScope.launch {
            try {
                executeConfirmedCopyInternal(preview, includeOverlapping)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _statusMessage.value = "Nothing copied. Check both days and try again."
            } finally {
                copyInFlight.set(false)
                _isCopyingMeals.value = false
            }
        }
    }

    suspend fun confirmPendingCopySuspend(includeOverlapping: Boolean): CopyFoodBatchResult? {
        val preview = _pendingCopyPreview.value ?: return null
        if (!copyInFlight.compareAndSet(false, true)) return null
        _isCopyingMeals.value = true
        _pendingCopyPreview.value = null
        return try {
            executeConfirmedCopyInternal(preview, includeOverlapping)
        } finally {
            copyInFlight.set(false)
            _isCopyingMeals.value = false
        }
    }

    private suspend fun executeConfirmedCopyInternal(
        preview: CopyFoodPreview,
        includeOverlapping: Boolean
    ): CopyFoodBatchResult {
        val batch = repository.copyFoodsFromDateTracked(
            fromDateKey = preview.fromDateKey,
            toDateKey = preview.toDateKey,
            mealSlot = preview.mealSlot,
            includeOverlapping = includeOverlapping, expected = preview
        )
        val todayKey = _todayKeyFlow.value
        if (batch.insertedIds.isNotEmpty()) {
            _lastCopyBatch.value = batch
            _statusMessage.value = NutritionCopyDateHelper.copiedSuccessMessage(
                fromDateKey = preview.fromDateKey,
                toDateKey = preview.toDateKey,
                mealSlot = preview.mealSlot,
                insertedCount = batch.insertedIds.size,
                todayDateKey = todayKey
            )
        } else {
            _statusMessage.value = NutritionCopyDateHelper.skippedAllOverlapMessage(
                fromDateKey = preview.fromDateKey,
                toDateKey = preview.toDateKey,
                skippedDuplicates = batch.skippedDuplicates,
                todayDateKey = todayKey
            )
        }
        return batch
    }

    fun dismissPendingCopy() {
        _pendingCopyPreview.value = null
    }

    fun dismissLastCopyUndo() {
        _lastCopyBatch.value = null
    }

    fun undoLastCopyBatch() {
        viewModelScope.launch {
            undoLastCopyBatchSuspend()
        }
    }

    suspend fun undoLastCopyBatchSuspend(): Int {
        return deleteUndoMutex.withLock {
            val batch = _lastCopyBatch.value ?: return@withLock 0
            _lastCopyBatch.value = null
            val batchIdSet = batch.insertedIds.toSet()

            // Invalidate any pending deletion Undo tokens for rows belonging to this copied batch
            // and cancel their timers, while keeping unrelated deletion Undo tokens usable (#9).
            val (invalidated, retained) = _pendingDeletedFoods.value.partition { it.entry.id in batchIdSet }
            invalidated.forEach { deleteExpiryJobs.remove(it.token)?.cancel() }
            if (invalidated.isNotEmpty()) {
                _pendingDeletedFoods.value = retained
            }

            val removed = repository.undoCopiedFoodBatch(batch.insertedIds, batch.insertedRows)
            _statusMessage.value = if (removed > 0) {
                "Undid copy — removed $removed copied item(s)."
            } else if (invalidated.isNotEmpty()) {
                "Undid copy — copied items were already removed."
            } else {
                "Copied items were already removed."
            }
            removed
        }
    }

    private val _removedFavorite = MutableStateFlow<FavoriteFoodEntity?>(null)
    val removedFavorite = _removedFavorite.asStateFlow()

    fun saveFoodAsFavorite(food: FoodLogEntity) {
        viewModelScope.launch {
            val added = repository.database.withTransaction {
                val favorite = food.asFavorite()
                if (repository.database.nutritionDao().getAllFavoriteFoodsOnce().any { it.matches(favorite) }) false
                else { repository.saveFavoriteFood(favorite); true }
            }
            _statusMessage.value = if (added) "Saved ${food.name} to Favorites." else "Already in Favorites."
        }
    }

    // The coroutine delay can be postponed while Android suspends the app.
    // Validate age on the action too. Only the newest deletion can be restored.
    private var removedFavoriteAt = 0L

    fun undoFavorite(item: FavoriteFoodEntity) {
        if (!_removedFavorite.compareAndSet(item, null)) return
        if (monotonicNowMs() - removedFavoriteAt !in 0L until 8000L) {
            _statusMessage.value = "Undo expired. Add the food to favorites again from the diary."
            return
        }
        viewModelScope.launch {
            try {
                repository.database.withTransaction {
                    val items = repository.database.nutritionDao().getAllFavoriteFoodsOnce()
                    if (items.none { it.matches(item) }) repository.saveFavoriteFood(item.copy(id = 0))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _statusMessage.value = "Could not restore this favorite. Add it again from the diary."
            }
        }
    }

    fun logFavoriteFood(fav: FavoriteFoodEntity, slot: MealSlot) {
        logFood(
            mealSlot = slot,
            name = fav.name,
            brand = fav.brand, barcode = fav.barcode, labelSource = fav.labelSource, missingFields = fav.missingFields,
            servingGrams = fav.servingGrams,
            calories = fav.calories,
            proteinG = fav.proteinG,
            carbsG = fav.carbsG,
            fatG = fav.fatG,
            fiberG = fav.fiberG,
            sugarG = fav.sugarG,
            satFatG = fav.satFatG,
            sodiumMg = fav.sodiumMg,
            vitaminAMcg = fav.vitaminAMcg,
            vitaminCMg = fav.vitaminCMg,
            vitaminDMcg = fav.vitaminDMcg,
            vitaminB12Mcg = fav.vitaminB12Mcg,
            calciumMg = fav.calciumMg,
            ironMg = fav.ironMg,
            potassiumMg = fav.potassiumMg,
            magnesiumMg = fav.magnesiumMg,
            zincMg = fav.zincMg,
            healthScore = fav.healthScore,
            imageUrl = fav.imageUrl,
            servingType = if (fav.servingGrams <= 0.0) FoodServingType.CALORIE_ONLY else FoodServingType.MEASURED_GRAMS
        )
    }

    fun deleteFavoriteFood(id: Long) {
        viewModelScope.launch {
            val deleted = try {
                repository.database.withTransaction {
                    val entry = repository.database.nutritionDao().getAllFavoriteFoodsOnce().find { it.id == id }
                    if (entry != null) repository.deleteFavoriteFood(entry.id)
                    entry
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _statusMessage.value = "Could not remove this favorite. Please retry."
                null
            } ?: return@launch
            removedFavoriteAt = monotonicNowMs()
            _removedFavorite.value = deleted
            delay(8000)
            _removedFavorite.compareAndSet(deleted, null)
        }
    }

    fun addHydration(amountMl: Int) {
        val date = _selectedDateKey.value
        viewModelScope.launch {
            if (!tracking.logWater(date, amountMl)) return@launch
            val waterUnit = prefsRepo?.preferencesFlow?.first()?.waterUnit ?: WaterUnit.ML
            _statusMessage.value = "+${UnitFormatters.formatWater(amountMl, waterUnit)} water logged."
        }
    }

    fun deleteHydration(id: Long) {
        viewModelScope.launch { repository.deleteHydration(id) }
    }

    fun saveCalculatorProfile(
        weightKg: Double,
        heightCm: Double,
        ageYears: Int,
        sex: BiologicalSex,
        activity: ActivityLevel,
        goal: FitnessGoal,
        proteinPct: Int,
        carbsPct: Int,
        fatPct: Int
    ) {
        val targets = CoreMetricDomain.calculateTargets(
            weightKg = weightKg,
            heightCm = heightCm,
            ageYears = ageYears,
            sex = sex,
            activity = activity,
            goal = goal,
            proteinPct = proteinPct,
            carbsPct = carbsPct,
            fatPct = fatPct
        )
        val profile = CoreMetricDomain.toProfileEntity(
            weightKg = weightKg,
            heightCm = heightCm,
            ageYears = ageYears,
            sex = sex,
            activity = activity,
            goal = goal,
            targets = targets
        )
        viewModelScope.launch {
            repository.saveNutritionProfile(profile)
            prefsRepo?.setProfileConfigured(true)
            _statusMessage.value = "Daily target updated to ${targets.targetCalories} kcal."
        }
    }

    fun updateCustomTargets(
        calorieTarget: Int,
        proteinTargetG: Int,
        carbsTargetG: Int,
        fatTargetG: Int,
        waterTargetMl: Int
    ) {
        val current = uiState.value.profile
        viewModelScope.launch {
            repository.saveNutritionProfile(
                current.copy(
                    calorieTarget = calorieTarget.coerceIn(1000, 7000),
                    proteinTargetG = proteinTargetG.coerceIn(30, 450),
                    carbsTargetG = carbsTargetG.coerceIn(20, 800),
                    fatTargetG = fatTargetG.coerceIn(20, 250),
                    waterTargetMl = waterTargetMl.coerceIn(800, 8000)
                )
            )
            prefsRepo?.setProfileConfigured(true)
            _statusMessage.value = "Daily nutrition & hydration targets saved."
        }
    }

    fun applyAdaptiveTdeeTargets(report: AdaptiveTdeeReport) {
        val current = uiState.value.profile
        viewModelScope.launch {
            repository.saveNutritionProfile(
                current.copy(
                    calorieTarget = report.recommendedCalorieTarget.coerceIn(1200, 6500),
                    proteinTargetG = report.proteinTargetG.coerceIn(50, 400),
                    carbsTargetG = report.carbsTargetG.coerceIn(30, 800),
                    fatTargetG = report.fatTargetG.coerceIn(30, 220)
                )
            )
            prefsRepo?.setProfileConfigured(true)
            _statusMessage.value = "Applied adaptive TDEE target: ${report.recommendedCalorieTarget} kcal (${report.proteinTargetG}P / ${report.carbsTargetG}C / ${report.fatTargetG}F)."
        }
    }

    fun logMealPrepBatchPortion(
        recipeName: String,
        totalCalories: Double,
        totalProteinG: Double,
        totalCarbsG: Double,
        totalFatG: Double,
        servingsSplit: Int,
        mealSlot: MealSlot,
        saveAsRecipe: Boolean,
        ingredientsCsv: String,
        addIngredientsToGrocery: Boolean,
        totalGrams: Double? = null
    ) {
        val cleanName = recipeName.trim()
        if (cleanName.isBlank()) {
            _statusMessage.value = "Enter a batch meal name."
            return
        }
        val portions = servingsSplit.coerceIn(1, 20)
        if (totalGrams != null && (!totalGrams.isFinite() || totalGrams < portions)) {
            _statusMessage.value = "Enter at least one gram per portion or leave the weight blank."
            return
        }
        val perGrams = totalGrams?.div(portions)
        val perKcal = totalCalories.coerceAtLeast(0.0) / portions
        val perP = totalProteinG.coerceAtLeast(0.0) / portions
        val perC = totalCarbsG.coerceAtLeast(0.0) / portions
        val perF = totalFatG.coerceAtLeast(0.0) / portions

        val dateKey = _selectedDateKey.value
        changeFuel {
            repository.database.withTransaction {
                repository.addFoodLog(
                    FoodLogEntity(
                        dateKey = dateKey,
                        mealSlot = mealSlot.key,
                        name = "$cleanName (1/$portions batch)",
                        brand = "Meal Prep Batch",
                        servingGrams = perGrams ?: 0.0,
                        servingType = if (perGrams == null) FoodServingType.CALORIE_ONLY else FoodServingType.MEASURED_GRAMS,
                        calories = perKcal,
                        proteinG = perP,
                        carbsG = perC,
                        fatG = perF
                    )
                )
                if (saveAsRecipe) {
                    repository.saveRecipe(
                        SavedRecipeEntity(
                            name = cleanName,
                            ingredientsSummary = ingredientsCsv.trim(),
                            servings = portions,
                            servingGrams = perGrams ?: 0.0,
                            caloriesPerServing = perKcal,
                            proteinPerServingG = perP,
                            carbsPerServingG = perC,
                            fatPerServingG = perF
                        )
                    )
                }
                if (addIngredientsToGrocery && ingredientsCsv.isNotBlank()) {
                    ingredientsCsv
                        .split(",", "\n", ";")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { item ->
                            repository.addGroceryItem(name = item, quantityLabel = "Batch x$portions", aisle = null)
                        }
                }
            }
            _statusMessage.value = "Logged 1/$portions of $cleanName (${perKcal.toInt()} kcal • ${perP.toInt()}g P)."
        }
    }

    // --- Barcode Quality Scanner & Alternatives (#109) ---
    fun lookupBarcode(code: String) {
        val clean = code.filter { it.isDigit() }
        if (clean.length < 6) {
            barcodeGeneration++
            barcodeLookupJob?.cancel()
            alternativesJob?.cancel()
            _barcodeState.value = BarcodeLookupState.Error(
                barcode = code,
                message = "Barcode must contain at least 6 digits.",
                reason = BarcodeLookupFailureReason.INVALID_BARCODE
            )
            return
        }
        val current = _barcodeState.value
        if (current is BarcodeLookupState.Loading && current.barcode == clean && barcodeLookupJob?.isActive == true) {
            return
        }

        val gen = ++barcodeGeneration
        barcodeLookupJob?.cancel()
        alternativesJob?.cancel()
        _barcodeState.value = BarcodeLookupState.Loading(clean)
        barcodeLookupJob = viewModelScope.launch {
            val result = barcodeLookupFetcher(clean)
            if (gen != barcodeGeneration) return@launch
            result.fold(
                onSuccess = { product ->
                    val shouldLoadSwaps = product.hasSufficientRatingData &&
                        product.healthScore < 65 &&
                        !product.primaryCategoryTag.isNullOrBlank()
                    _barcodeState.value = BarcodeLookupState.Found(
                        product = product,
                        alternatives = emptyList(),
                        loadingAlternatives = shouldLoadSwaps
                    )
                    if (shouldLoadSwaps) {
                        alternativesJob?.cancel()
                        alternativesJob = viewModelScope.launch {
                            val swaps = alternativesFetcher(product)
                            if (gen != barcodeGeneration) return@launch
                            val latest = _barcodeState.value
                            if (latest is BarcodeLookupState.Found && latest.product.barcode == product.barcode) {
                                _barcodeState.value = latest.copy(
                                    alternatives = swaps,
                                    loadingAlternatives = false
                                )
                            }
                        }
                    }
                },
                onFailure = { error ->
                    if (gen != barcodeGeneration) return@launch
                    val reason = when (error) {
                        is BarcodeLookupException -> error.reason
                        is NoSuchElementException -> BarcodeLookupFailureReason.NOT_FOUND
                        is IllegalArgumentException -> BarcodeLookupFailureReason.INVALID_BARCODE
                        else -> BarcodeLookupFailureReason.OFFLINE_OR_NETWORK
                    }
                    _barcodeState.value = BarcodeLookupState.Error(
                        barcode = clean,
                        message = error.localizedMessage ?: "Product lookup failed.",
                        reason = reason
                    )
                }
            )
        }
    }

    internal fun inspectSearchResult(product: ScannedFoodProduct) {
        val local = fuelRecords.value.find { it.recordKey == "label:" + product.barcode }
        inspectProductDirectly(local?.let { PackageLabel.read(org.json.JSONObject(it.payload)).product() } ?: product)
    }

    fun inspectProductDirectly(product: ScannedFoodProduct) {
        val gen = ++barcodeGeneration
        barcodeLookupJob?.cancel()
        alternativesJob?.cancel()
        val shouldLoadSwaps = product.hasSufficientRatingData &&
            product.healthScore < 65 &&
            !product.primaryCategoryTag.isNullOrBlank()
        _barcodeState.value = BarcodeLookupState.Found(
            product = product,
            alternatives = emptyList(),
            loadingAlternatives = shouldLoadSwaps
        )
        if (shouldLoadSwaps) {
            alternativesJob = viewModelScope.launch {
                val swaps = alternativesFetcher(product)
                if (gen != barcodeGeneration) return@launch
                val latest = _barcodeState.value
                if (latest is BarcodeLookupState.Found && latest.product.barcode == product.barcode) {
                    _barcodeState.value = latest.copy(
                        alternatives = swaps,
                        loadingAlternatives = false
                    )
                }
            }
        }
    }

    fun clearBarcodeState() {
        barcodeGeneration++
        barcodeLookupJob?.cancel()
        alternativesJob?.cancel()
        barcodeLookupJob = null
        alternativesJob = null
        _barcodeState.value = BarcodeLookupState.Idle
    }

    // --- Live Food Database Search (#31, Audit 21) ---
    fun updateSearchQuery(query: String) {
        val changed = query.trim() != _searchQuery.value.trim()
        _searchQuery.value = query
        if (changed || query.isBlank()) {
            searchGeneration++
            searchJob?.cancel()
            searchJob = null
            _searchState.value = FoodSearchState.Idle
        }
    }

    fun searchFoods(query: String) {
        val trimmed = query.trim()
        if (_searchQuery.value.trim() == trimmed && searchJob?.isActive == true &&
            _searchState.value == FoodSearchState.Loading) return
        _searchQuery.value = query
        val gen = ++searchGeneration
        searchJob?.cancel()
        if (trimmed.isEmpty()) {
            _searchState.value = FoodSearchState.Idle
            return
        }
        if (trimmed.length < 2) {
            _searchState.value = FoodSearchState.Error("Enter at least 2 characters to search.")
            return
        }
        _searchState.value = FoodSearchState.Loading
        searchJob = viewModelScope.launch {
            val res = try {
                searchFoodsFetcher(trimmed)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                if (gen == searchGeneration) _searchState.value = FoodSearchState.Idle
                throw cancelled
            }
            if (res.exceptionOrNull() is kotlinx.coroutines.CancellationException) {
                if (gen == searchGeneration) _searchState.value = FoodSearchState.Idle
                return@launch
            }
            if (gen != searchGeneration) return@launch
            res.fold(
                onSuccess = { items ->
                    if (gen != searchGeneration) return@launch
                    _searchState.value = FoodSearchState.Results(trimmed, items)
                },
                onFailure = { err ->
                    if (gen != searchGeneration) return@launch
                _searchState.value = FoodSearchState.Error("Food search is offline. Try again or add this food manually.")
                }
            )
        }
    }

    fun clearFoodSearch() {
        searchGeneration++
        searchJob?.cancel()
        searchJob = null
        _searchQuery.value = ""
        _searchState.value = FoodSearchState.Idle
    }

    // Drafts survive configuration changes without writing clipboard data to disk or a Bundle.
    internal var recipeDraft by androidx.compose.runtime.mutableStateOf<RecipeDraft?>(null)
        private set

    internal fun openPaste() {
        if (recipeDraft == null) recipeDraft = RecipeDraft()
    }

    internal fun dismissPaste() {
        if (recipeDraft?.saving != true) recipeDraft = null
    }

    internal fun savePaste(recipe: SavedRecipeEntity) {
        val draft = recipeDraft ?: return
        if (draft.saving) return
        draft.saving = true
        viewModelScope.launch {
            try {
                repository.saveRecipe(recipe)
                recipeDraft = null
                _statusMessage.value = "Saved recipe ${recipe.name}."
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                draft.saving = false
                draft.saveFailed = true
            }
        }
    }

    // --- Saved Recipes & Custom Meals ---
    fun saveRecipe(
        name: String,
        ingredientsSummary: String,
        servings: Int,
        servingGrams: Double,
        caloriesPerServing: Double,
        proteinG: Double,
        carbsG: Double,
        fatG: Double,
        fiberG: Double,
        sugarG: Double,
        sodiumMg: Double
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.saveRecipe(
                SavedRecipeEntity(
                    name = name.trim(),
                    ingredientsSummary = ingredientsSummary.trim(),
                    servings = servings.coerceAtLeast(1),
                    servingGrams = servingGrams.coerceAtLeast(10.0),
                    caloriesPerServing = caloriesPerServing.coerceAtLeast(0.0),
                    proteinPerServingG = proteinG.coerceAtLeast(0.0),
                    carbsPerServingG = carbsG.coerceAtLeast(0.0),
                    fatPerServingG = fatG.coerceAtLeast(0.0),
                    fiberPerServingG = fiberG.coerceAtLeast(0.0),
                    sugarPerServingG = sugarG.coerceAtLeast(0.0),
                    sodiumPerServingMg = sodiumMg.coerceAtLeast(0.0)
                )
            )
            _statusMessage.value = "Saved recipe \"${name.trim()}\"."
        }
    }

    fun logSavedRecipe(recipe: SavedRecipeEntity, mealSlot: MealSlot, servingsCount: Double = 1.0) {
        val mult = servingsCount.takeIf { it.isFinite() && it in 0.25..100.0 } ?: return
        logFood(
            mealSlot = mealSlot,
            name = recipe.name,
            brand = "Saved Recipe",
            servingGrams = recipe.servingGrams * mult,
            servingType = if (recipe.servingGrams > 0) FoodServingType.MEASURED_GRAMS else FoodServingType.CALORIE_ONLY,
            calories = recipe.caloriesPerServing * mult,
            proteinG = recipe.proteinPerServingG * mult,
            carbsG = recipe.carbsPerServingG * mult,
            fatG = recipe.fatPerServingG * mult,
            fiberG = recipe.fiberPerServingG * mult,
            sugarG = recipe.sugarPerServingG * mult,
            sodiumMg = recipe.sodiumPerServingMg * mult
        )
    }

    fun editRecipe(recipe: SavedRecipeEntity) {
        viewModelScope.launch {
            val saved = repository.database.withTransaction {
                if (repository.database.nutritionDao().getSavedRecipesOnce().none { it.id == recipe.id }) false
                else { repository.saveRecipe(recipe); true }
            }
            _statusMessage.value = if (saved) "Recipe updated. Previous diary entries are unchanged."
                else "Recipe no longer exists."
        }
    }

    fun deleteRecipe(id: Long) {
        viewModelScope.launch {
            repository.deleteRecipe(id)
            _statusMessage.value = "Recipe removed."
        }
    }

    // --- Intermittent Fasting Tracker ---
    fun startFasting(protocolLabel: String, targetHours: Int) {
        viewModelScope.launch {
            val hours = tracking.startFast(protocolLabel, targetHours)
            _statusMessage.value = "Started $protocolLabel intermittent fast ($hours h)."
        }
    }

    fun endActiveFasting() {
        val active = uiState.value.activeFasting ?: return
        viewModelScope.launch {
            tracking.finishFast(active.id)
            _statusMessage.value = "Fasting session completed!"
        }
    }

    // --- Smart Grocery List ---
    fun addGroceryItem(name: String, quantity: String, aisle: String?) {
        viewModelScope.launch {
            repository.addGroceryItem(name, quantity, aisle)
        }
    }

    fun toggleGroceryItem(id: Long, checked: Boolean) {
        viewModelScope.launch {
            repository.setGroceryChecked(id, checked)
        }
    }

    fun deleteGroceryItem(id: Long) {
        viewModelScope.launch {
            val removed = try {
                repository.takeAndDeleteGroceryItem(id)
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                _statusMessage.value = "Could not delete grocery item (${err.localizedMessage ?: "storage error"})."
                return@launch
            } ?: return@launch
            auxiliaryUndoQueue.enqueue(
                label = "Removed grocery \"${removed.name}\"",
                payload = NutritionAuxiliaryUndo.GroceryItem(removed)
            )
        }
    }

    fun clearCheckedGroceries() {
        viewModelScope.launch {
            val cleared = try {
                repository.takeAndClearCheckedGroceries()
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                _statusMessage.value = "Could not clear checked groceries (${err.localizedMessage ?: "storage error"})."
                return@launch
            }
            if (cleared.isNotEmpty()) {
                auxiliaryUndoQueue.enqueue(
                    label = "Cleared ${cleared.size} checked grocery item(s)",
                    payload = NutritionAuxiliaryUndo.ClearedGroceries(cleared)
                )
            }
        }
    }

    fun autoGenerateGroceries() {
        viewModelScope.launch {
            val hasSources = uiState.value.savedRecipes.isNotEmpty()
            val added = repository.generateGroceriesFromMealPlansAndRecipes(includeFamilyPlans = false)
            _statusMessage.value = when {
                added > 0 -> "Added $added item(s) from your recipes."
                hasSources -> "All ingredients from your recipes are already on your grocery list."
                else -> "Add recipe ingredients first or copy a plan from Family."
            }
        }
    }

    // --- Daily Supplement & Creatine Stack ---
    internal fun editSupplement(item: SupplementHabitStatus, name: String, dose: String) {
        changeFuel {
            val dao = repository.database.wellnessDao()
            repository.database.withTransaction {
                check(dao.getAllHabitsOnce().find { it.id == item.habit.id } == item.habit)
                dao.upsertHabit(item.habit.copy(name = name, targetLabel = dose))
            }
        }
    }

    fun toggleSupplement(item: SupplementHabitStatus) {
        val day = _selectedDateKey.value
        viewModelScope.launch {
            repository.toggleHabitCompletion(item.habit.id, day, item.completedToday)
        }
    }

    fun addSupplementHabit(name: String, doseLabel: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.addHabit(name = name.trim(), category = "Supplement", targetLabel = doseLabel.trim().ifBlank { "Daily" })
            _statusMessage.value = "Added $name to your daily supplement stack."
        }
    }

    fun deleteSupplementHabit(id: Long) {
        viewModelScope.launch {
            deleteSupplementHabitSuspend(id)
        }
    }

    suspend fun deleteSupplementHabitSuspend(id: Long): PendingUndoEntry<NutritionAuxiliaryUndo>? {
        val snapshot = try {
            repository.takeAndDeleteHabit(id)
        } catch (e: CancellationException) {
            throw e
        } catch (err: Throwable) {
            _statusMessage.value = "Could not remove supplement (${err.localizedMessage ?: "storage error"})."
            return null
        } ?: return null
        return auxiliaryUndoQueue.enqueue(
            label = "Removed supplement \"${snapshot.habit.name}\"",
            payload = NutritionAuxiliaryUndo.SupplementHabit(snapshot)
        )
    }

    fun undoAuxiliaryDeletion(token: Long? = null) {
        viewModelScope.launch {
            undoAuxiliaryDeletionSuspend(token)
        }
    }

    suspend fun undoAuxiliaryDeletionSuspend(token: Long? = null): Boolean {
        val outcome = auxiliaryUndoQueue.undo(token) { payload ->
            when (payload) {
                is NutritionAuxiliaryUndo.SupplementHabit -> repository.restoreHabitSnapshot(payload.snapshot)
                is NutritionAuxiliaryUndo.GroceryItem -> repository.restoreGroceryItem(payload.item)
                is NutritionAuxiliaryUndo.ClearedGroceries -> repository.restoreGroceryItems(payload.items)
            }
        }
        return outcome.fold(
            onSuccess = { restored ->
                if (restored != null) {
                    _statusMessage.value = when (val p = restored.payload) {
                        is NutritionAuxiliaryUndo.SupplementHabit -> "Restored \"${p.snapshot.habit.name}\" (${p.snapshot.completions.size} check-in(s))."
                        is NutritionAuxiliaryUndo.GroceryItem -> "Restored grocery \"${p.item.name}\"."
                        is NutritionAuxiliaryUndo.ClearedGroceries -> "Restored ${p.items.size} checked grocery item(s)."
                    }
                    true
                } else {
                    false
                }
            },
            onFailure = { err ->
                _statusMessage.value = "Could not restore deleted item (${err.localizedMessage ?: "storage error"})."
                false
            }
        )
    }

    fun dismissAuxiliaryUndo(token: Long? = null) {
        viewModelScope.launch {
            auxiliaryUndoQueue.dismiss(token)
        }
    }

    companion object {
        fun factory(
            repository: CoreMetricRepository,
            prefsRepo: UserPreferencesRepository? = null
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return NutritionViewModel(repository, prefsRepo) as T
                }
            }
    }
}

internal fun FoodLogEntity.asFavorite() = FavoriteFoodEntity(
    barcode = barcode, labelSource = labelSource, missingFields = missingFields,
    name = name,
    brand = brand,
    servingGrams = servingGrams,
    calories = calories,
    proteinG = proteinG,
    carbsG = carbsG,
    fatG = fatG,
    fiberG = fiberG,
    sugarG = sugarG,
    satFatG = satFatG,
    sodiumMg = sodiumMg,
    vitaminAMcg = vitaminAMcg,
    vitaminCMg = vitaminCMg,
    vitaminDMcg = vitaminDMcg,
    vitaminB12Mcg = vitaminB12Mcg,
    calciumMg = calciumMg,
    ironMg = ironMg,
    potassiumMg = potassiumMg,
    magnesiumMg = magnesiumMg,
    zincMg = zincMg,
    healthScore = healthScore,
    imageUrl = imageUrl
)

internal fun FavoriteFoodEntity.matches(other: FavoriteFoodEntity): Boolean {
    fun FavoriteFoodEntity.identity() = copy(
        name = name.trim().lowercase(), brand = brand.trim().lowercase(),
        id = 0, createdAtEpochMs = 0, imageUrl = null, healthScore = null
    )
    return identity() == other.identity()
}

internal fun recipePortion(raw: String): Double? =
    raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.25..100.0 }
