package app.rynpace.github.ui.nutrition
import app.rynpace.github.data.local.hasEnergy
import app.rynpace.github.data.local.incompleteNutrition

import app.rynpace.github.ui.labelRes
import androidx.compose.ui.res.pluralStringResource
import app.rynpace.github.ui.confirmRemoval
import app.rynpace.github.data.DailyEnergy
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.R
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.FavoriteFoodEntity
import app.rynpace.github.data.local.FoodServingType
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.ui.components.CoreMetricScreenHeader
import app.rynpace.github.ui.components.EditorialImageHeroCard
import app.rynpace.github.ui.components.LocalAiHubController
import app.rynpace.github.ui.components.WeeklyCalendarStrip
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.HydrationSkyContainer
import app.rynpace.github.ui.theme.PlasmaMagenta


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutritionScreen(
    viewModel: NutritionViewModel,
    prefs: UserPreferences,
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    barcodeAiBarcode: String? = null,
    isAnalyzingBarcodeAi: Boolean = false,
    barcodeAiAdvice: String? = null,
    barcodeAiError: String? = null,
    onAskBarcodeAi: (ScannedFoodProduct, Int?, Int?) -> Unit = { _, _, _ -> },
    onClearBarcodeAi: () -> Unit = {},
    quickEntry: Boolean = false,
    openMealSearch: Boolean = false,
    consumeMealSearch: () -> Unit = {},
    consumeQuickEntry: () -> Unit = {},
    workoutSessions: List<app.rynpace.github.data.local.WorkoutSessionWithSets> = emptyList()
) {
    val aiController = LocalAiHubController.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val diaryDates by viewModel.diaryDates.collectAsStateWithLifecycle()
    val loggedDays = remember(diaryDates) { diaryDates.toSet() }
    val barcodeState by viewModel.barcodeState.collectAsStateWithLifecycle()
    val searchState by viewModel.searchState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val groceryItems by viewModel.groceryItems.collectAsStateWithLifecycle()
    val favoriteFoods by viewModel.favoriteFoods.collectAsStateWithLifecycle()
    val removedFavorite by viewModel.removedFavorite.collectAsStateWithLifecycle()
    val supplements by viewModel.supplements.collectAsStateWithLifecycle()
    val hasTrainedOnSelectedDate = state.trained
    val adaptiveTdee by viewModel.adaptiveTdee.collectAsStateWithLifecycle()
    val recentFoodLogs56d by viewModel.recentFoodLogs56d.collectAsStateWithLifecycle()
    val cycleLogs by viewModel.cycleLogs.collectAsStateWithLifecycle()
    val statusMsg by viewModel.statusMessage.collectAsStateWithLifecycle()
    val isCopyingMeals by viewModel.isCopyingMeals.collectAsStateWithLifecycle()
    val pendingCopyPreview by viewModel.pendingCopyPreview.collectAsStateWithLifecycle()
    val lastCopyBatch by viewModel.lastCopyBatch.collectAsStateWithLifecycle()
    val activeUndoDeletion by viewModel.activeUndoDeletion.collectAsStateWithLifecycle()

    val adjustments = remember(state.dateKey, prefs, cycleLogs, hasTrainedOnSelectedDate) {
        FuelAdjustments(state.dateKey, prefs, cycleLogs, hasTrainedOnSelectedDate)
    }
    val cycleGuidance = adjustments.guidance
    val trainingDayBoostActive = adjustments.training
    val effectiveExtraKcal = adjustments.kcal
    val effectiveExtraCarbsG = adjustments.carbsG
    val dayBudget = DailyEnergy.budget(state.profile.calorieTarget.takeIf { state.hasConfiguredTargets },
        effectiveExtraKcal, state.exerciseCaloriesBurned, state.consumedCalories)

    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) }
    var guestBannerDismissed by rememberSaveable { mutableStateOf(false) }
    var showSearchSheet by rememberSaveable { mutableStateOf(false) }
    var showQuickAddDialog by rememberSaveable { mutableStateOf(false) }
    var showDescribeMealSheet by rememberSaveable { mutableStateOf(false) }
    var showNutritionLabSheet by rememberSaveable { mutableStateOf(false) }
    var showBatchSplitterDialog by rememberSaveable { mutableStateOf(false) }
    var favoriteTargetSlot by rememberSaveable { mutableStateOf(MealSlotSelector.resolveInitialSlot(selectedDateKey = state.dateKey)) }
    var lastSelectedMealSlot by rememberSaveable { mutableStateOf<MealSlot?>(null) }
    var scannerTargetSlot by rememberSaveable { mutableStateOf<MealSlot?>(null) }
    var searchTargetSlot by rememberSaveable { mutableStateOf<MealSlot?>(null) }
    var manualAddSlot by rememberSaveable { mutableStateOf<MealSlot?>(null) }
    var manualName by rememberSaveable { mutableStateOf("") }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var organizeId by rememberSaveable { mutableStateOf<Long?>(null) }
    val records by viewModel.fuelRecords.collectAsStateWithLifecycle()
    val changes by viewModel.foodChanges.collectAsStateWithLifecycle()
    val portions = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val activeMeal = MealSlotSelector.resolveInitialSlot(null, lastSelectedMealSlot, state.dateKey)
    LaunchedEffect(activeMeal) { favoriteTargetSlot = activeMeal }

    var showSecondaryInsights by rememberSaveable { mutableStateOf(false) }
    val diaryListState = androidx.compose.runtime.key(selectedSubTab) { rememberLazyListState() }
    val coroutineScope = rememberCoroutineScope()

    val expandedSlots = remember {
        mutableStateMapOf(
            *MealSlot.entries.map { it to (it == activeMeal) }.toTypedArray()
        )
    }
    LaunchedEffect(state.dateKey, state.foodLogs) {
        expandedSlots[activeMeal] = true
        state.foodLogs.forEach { log ->
            val slot = MealSlot.entries.firstOrNull { it.key.equals(log.mealSlot, ignoreCase = true) }
            if (slot != null) expandedSlots[slot] = true
        }
    }

    LaunchedEffect(statusMsg) {
        statusMsg?.let {
            onShowMessage(it)
            viewModel.consumeStatusMessage()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CoreMetricScreenHeader(
            title = stringResource(R.string.tracking_fuel),
            subtitle = stringResource(R.string.app_name).uppercase(),
            onOpenSettings = onOpenSettings,
            modifier = Modifier.widthIn(max = 720.dp),
            trailingContent = {
                if (state.loggingStreakDays > 0) Surface(
                    shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocalFireDepartment,
                            contentDescription = stringResource(R.string.a11y_logging_streak),
                                tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = stringResource(R.string.feature_streak_days, state.loggingStreakDays),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        )

            FuelTabs(selectedSubTab) { selectedSubTab = it }
        if (selectedSubTab == 0) changes.lastOrNull()?.let { change ->
            TextButton(onClick = { viewModel.undoFoodEdit(change) }) {
                Text(stringResource(R.string.fu_undo, change.before.first().name))
            }
        }

        // Accessible Undo Banner for Deleted Food Entries (#10)
        removedFavorite?.let { favorite ->
            TextButton(onClick = { viewModel.undoFavorite(favorite) },
                modifier = Modifier.testTag("undo_remove_favorite")) {
                Text(stringResource(R.string.feature_undo_favorite, favorite.name))
            }
        }
        activeUndoDeletion?.let { deleted ->
            Surface(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("undo_delete_food_banner"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                tonalElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.feature_recent_delete, deleted.entry.name, deleted.entry.calories.toInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { viewModel.undoFoodDeletion(deleted.token) },
                        modifier = Modifier.testTag("undo_delete_food_button")
                    ) {
                        Text(
                            text = stringResource(R.string.ui_undo_caps),
                            color = MaterialTheme.colorScheme.inversePrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = { viewModel.dismissFoodDeletionUndo(deleted.token) },
                        modifier = Modifier.testTag("dismiss_undo_delete_food_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.a11y_dismiss_undo_delete),
                            tint = MaterialTheme.colorScheme.inverseOnSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        app.rynpace.github.ui.components.RecentRemoval(
            viewModel.pendingAuxiliaryDeletions.collectAsStateWithLifecycle().value,
            { token -> viewModel.undoAuxiliaryDeletion(token) },
            { token -> viewModel.dismissAuxiliaryUndo(token) }
        )

        // Accessible Undo Banner for Copied Meal Batch (#9)
        lastCopyBatch?.takeIf { it.insertedIds.isNotEmpty() }?.let { batch ->
            Surface(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("undo_copy_batch_banner"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = pluralStringResource(R.plurals.feature_copy_count, batch.insertedIds.size, batch.insertedIds.size, batch.fromDateKey),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = viewModel::undoLastCopyBatch,
                        modifier = Modifier.testTag("undo_copy_batch_button")
                    ) {
                        Text(
                            text = stringResource(R.string.ui_undo_caps),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = viewModel::dismissLastCopyUndo,
                        modifier = Modifier.testTag("dismiss_undo_copy_batch_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.a11y_dismiss_copy_undo),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = diaryListState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag("nutrition_diary_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (selectedSubTab) {
                // =========================================================================
                // SUB-TAB 0: DAILY FOOD DIARY & HYDRATION
                // =========================================================================
                0 -> {
                    item(key = "diary_date_nav") {
                        var chooseDate by rememberSaveable { mutableStateOf(false) }
                        Column {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton({ chooseDate = !chooseDate }, Modifier.weight(1f).testTag("diary_choose_date")) {
                                    Text(CoreMetricDomain.formatDisplayDate(state.dateKey),
                                        style = MaterialTheme.typography.titleSmall)
                                    Icon(if (chooseDate) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                                }
                                IconButton({ viewModel.shiftDate(-1) }) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.a11y_previous_day))
                                }
                                IconButton({ viewModel.shiftDate(1) }) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.a11y_next_day))
                                }
                            }
                            if (chooseDate) {
                                WeeklyCalendarStrip(
                                    selectedDateKey = state.dateKey,
                                    onSelectDateKey = { viewModel.selectDate(it); chooseDate = false },
                                    activeDateKeys = loggedDays
                                )
                                TextButton({ viewModel.resetToToday(); chooseDate = false }) {
                                    Text(stringResource(R.string.tr_today))
                                }
                            }
                        }
                    }

                    // 2. Luminous Obsidian Calorie & 3-Ring Macro Hero
                    item(key = "diary_macro_summary") {
                        DailyMacroSummaryCard(
                            state = state,
                            trainingDayBoostActive = trainingDayBoostActive && state.hasConfiguredTargets,
                            extraKcal = effectiveExtraKcal,
                            extraCarbsG = effectiveExtraCarbsG,
                            showGuestSetupBanner = !state.hasConfiguredTargets && !guestBannerDismissed,
                            onDismissGuestBanner = { guestBannerDismissed = true },
                            onConfigureTargets = onOpenSettings
                        )
                    }

                    // Direct 1-tap entry points for food search and barcode scanning.
                    item(key = "diary_primary_actions") {
                        FuelPrimaryActionsRow(
                            onAddFood = { searchTargetSlot = activeMeal; showSearchSheet = true },
                            onScanBarcode = { scannerTargetSlot = activeMeal }
                        )
                    }

                    // 1-tap logging for planned meals due today (hidden when none are scheduled).
                    item(key = "diary_planned_today") {
                        PlannedMealsTodayStrip(
                            dateKey = state.dateKey,
                            records = records,
                            vm = viewModel,
                            onOpenPlanTab = { selectedSubTab = 3 }
                        )
                    }

                    // 6. All 4 Meal Slot Cards directly accessible before secondary insights
                    items(MealSlot.entries, key = { "meal_slot_${it.name}" }) { slot ->
                        val foods = state.foodsForSlot(slot)
                    val expanded = expandedSlots[slot] ?: false
                        MealSlotCard(
                            slot = slot,
                            foods = foods,
                            favorites = favoriteFoods,
                            expanded = expanded,
                            onToggleExpand = {
                                lastSelectedMealSlot = slot
                                expandedSlots[slot] = !expanded
                            },
                            onSearchForSlot = {
                                lastSelectedMealSlot = slot
                                searchTargetSlot = MealSlotSelector.resolveInitialSlot(
                                    explicitSlot = slot,
                                    userSelectedSlot = lastSelectedMealSlot,
                                    selectedDateKey = state.dateKey
                                )
                                showSearchSheet = true
                            },
                            onCopyYesterdaySlot = {
                                lastSelectedMealSlot = slot
                                viewModel.copyYesterdaySlot(slot)
                            },
                            copySlotLabel = NutritionCopyDateHelper.copyMealSlotButtonLabel(state.dateKey),
                            onEditFood = {
                                lastSelectedMealSlot = slot
                                editingId = it.id
                            },
                            onSaveFavorite = viewModel::saveFoodAsFavorite,
                            onRemoveFavorite = viewModel::deleteFavoriteFood,
                            onDeleteFood = viewModel::deleteFood,
                            onOrganize = { organizeId = it.id }
                        )
                    }

                // Actions for the selected date
                    item(key = "diary_meals_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.ux_more_log),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = viewModel::copyYesterdayAll,
                                    enabled = !isCopyingMeals,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("copy_yesterday_all_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        NutritionCopyDateHelper.copyFullDayButtonLabel(
                                            selectedDateKey = state.dateKey,
                                            isCopying = isCopyingMeals
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                OutlinedButton(
                                    onClick = { showQuickAddDialog = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("quick_add_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.ui_quick_add))
                                }
                            }
                        }
                    }
                    // 7. 1-Tap Favorite Foods Quick-Log Strip
                    if (favoriteFoods.isNotEmpty()) {
                        item(key = "diary_favorites") {
                            FavoriteFoodsQuickLogCard(
                                favorites = favoriteFoods,
                                selectedSlot = favoriteTargetSlot,
                                onSelectSlot = {
                                    favoriteTargetSlot = it
                                    lastSelectedMealSlot = it
                                },
                                onLogFavorite = { fav ->
                                    lastSelectedMealSlot = favoriteTargetSlot
                                    viewModel.logFavoriteFood(fav, favoriteTargetSlot)
                                },
                                onRemoveFavorite = viewModel::deleteFavoriteFood
                            )
                        }
                    }

                    // 8. Core Daily Logs: Hydration & Supplements
                    item(key = "diary_hydration") {
                        val fuelHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                        HydrationTrackerCard(
                            state = state,
                            waterUnit = prefs.waterUnit,
                            onAddWater = { ml ->
                                fuelHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                viewModel.addHydration(ml)
                            },
                            onDeleteWater = viewModel::deleteHydration
                        )
                    }

                    item(key = "diary_supplements") {
                        val fuelHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                        SupplementStackCard(
                            supplements = supplements,
                            onToggleSupplement = { item ->
                                fuelHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                viewModel.toggleSupplement(item)
                            },
                            onAddPresetSupplement = viewModel::addSupplementHabit,
                            onDeleteSupplement = viewModel::deleteSupplementHabit,
                            onEdit = viewModel::editSupplement
                        )
                    }

                    item(key = "diary_what_fits_now") {
                        val remKcal = dayBudget?.let { (it.total - state.foodLogs.sumOf { food -> food.calories }).toInt() }
                            ?: (state.profile.calorieTarget - state.consumedCalories).toInt()
                        val remProtein = (state.profile.proteinTargetG - state.consumedProteinG).toInt()
                        WhatFitsNowAndProteinDotsCard(
                            todayLogs = state.foodLogs,
                            remainingKcal = remKcal,
                            remainingProteinG = remProtein,
                            activeSlot = activeMeal,
                            hasConfiguredTargets = state.hasConfiguredTargets,
                            onQuickLogWholeFood = { food, grams, slot ->
                                lastSelectedMealSlot = slot
                                val scale = grams / 100.0
                                viewModel.logFood(
                                    mealSlot = slot,
                                    name = food.name,
                                    servingGrams = grams,
                                    calories = food.kcalPer100g * scale,
                                    proteinG = food.proteinPer100g * scale,
                                    carbsG = food.carbsPer100g * scale,
                                    fatG = food.fatPer100g * scale,
                                    fiberG = (food.fiberPer100g ?: 0.0) * scale,
                                    vitaminCMg = (food.vitaminCMgPer100g ?: 0.0) * scale,
                                    calciumMg = (food.calciumMgPer100g ?: 0.0) * scale,
                                    ironMg = (food.ironMgPer100g ?: 0.0) * scale,
                                    potassiumMg = (food.potassiumMgPer100g ?: 0.0) * scale,
                                    magnesiumMg = (food.magnesiumMgPer100g ?: 0.0) * scale,
                                    healthScore = app.rynpace.github.data.nutrition.FoodQualityAndMicrosEngine.scorePackagedOrWholeFood(
                                        novaGroup = 1,
                                        additivesCount = 0,
                                        fiberPer100g = food.fiberPer100g ?: 0.0,
                                        proteinPer100g = food.proteinPer100g
                                    )
                                )
                            },
                            onOpenDescribeMeal = { showDescribeMealSheet = true },
                            onOpenNutritionLab = { showNutritionLabSheet = true }
                        )
                    }

                    item(key = "diary_diet_quality_micros") {
                        DailyDietQualityAndMicrosCard(
                            todayLogs = state.foodLogs,
                            weightKg = prefs.biometricWeightKg,
                            isFemale = prefs.isFemaleBiometric,
                            ageYears = prefs.biometricAgeYears
                        )
                    }

                    // 9. Collapsible Secondary Insights & AI Tools Section
                    item(key = "diary_secondary_insights_header") {
                        Card(
                            onClick = { showSecondaryInsights = !showSecondaryInsights },
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("nutrition_secondary_insights_toggle")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.ui_insights_ai_vision_meal_planner),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (showSecondaryInsights) {
                                            stringResource(R.string.tracking_collapse_hint)
                                        } else {
                                            stringResource(R.string.tracking_expand_hint)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = if (showSecondaryInsights) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (showSecondaryInsights) stringResource(R.string.tracking_collapse) else stringResource(R.string.tracking_expand),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (showSecondaryInsights) {
                        cycleGuidance?.let { guidance ->
                            item(key = "diary_cycle_guidance") {
                                CycleFuelContextBanner(guidance = guidance)
                            }
                        }

                        // AI Plate & Macro Photo Scanner Hero Card
                        item(key = "diary_ai_plate_hero") {
                            EditorialImageHeroCard(
                                imageRes = R.drawable.img_hero_plasma_plate_1797720731408,
                                badge = stringResource(R.string.tracking_vision_badge),
                                title = stringResource(R.string.tracking_vision_title),
                                subtitle = stringResource(R.string.tracking_vision_description),
                                accentColor = PlasmaMagenta,
                                height = 148.dp,
                                actionLabel = stringResource(R.string.tracking_scan),
                                onClick = { viewModel.aiSlot = activeMeal; aiController.onOpenMealLogger() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pulsemind_ai_plate_hero")
                            )
                        }

                        if (state.hasConfiguredTargets) {
                            // Adaptive Weekly TDEE Coach
                            item(key = "diary_adaptive_tdee") {
                                AdaptiveTdeeCoachCard(
                                    report = adaptiveTdee,
                                    weightUnit = prefs.weightUnit,
                                    onApplyTargets = viewModel::applyAdaptiveTdeeTargets
                                )
                            }
                        }
                    }
                }

                // =========================================================================
                // SUB-TAB 1: MICRONUTRIENTS (24), AMINO ACIDS (9) & FASTING
                // =========================================================================
                1 -> {
                    item(key = "micros_essential_amino_acids") {
                        EssentialAminoAcidsCard(
                            foods = state.foodLogs,
                            weightKg = prefs.biometricWeightKg,
                            isFemale = prefs.isFemaleBiometric,
                            ageYears = prefs.biometricAgeYears
                        )
                    }
                    item(key = "micros_24_panel") {
                        CronometerMicronutrientsCard(
                            micros = state.micros,
                            foods = state.foodLogs,
                            weightKg = prefs.biometricWeightKg,
                            isFemale = prefs.isFemaleBiometric,
                            ageYears = prefs.biometricAgeYears
                        )
                    }
                    item(key = "micros_fasting_card") {
                        IntermittentFastingCard(
                            activeFasting = state.activeFasting,
                            onStartFasting = viewModel::startFasting,
                            onEndFasting = viewModel::endActiveFasting
                        )
                    }
                }

                // =========================================================================
                // SUB-TAB 2: SAVED RECIPES & SINGLE SMART GROCERY LIST
                // =========================================================================
                2 -> {
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Box(modifier = Modifier.padding(top = 16.dp)) {
                                SavedRecipesSheet(
                                    pasteModel = viewModel,
                                    recipes = state.savedRecipes,
                                    initialMealSlot = MealSlotSelector.resolveInitialSlot(
                                        explicitSlot = null,
                                        userSelectedSlot = lastSelectedMealSlot,
                                        selectedDateKey = state.dateKey
                                    ),
                                    onEditRecipe = viewModel::editRecipe,
                                    onLogRecipe = { recipe, slot, portion ->
                                        lastSelectedMealSlot = slot
                                        viewModel.logSavedRecipe(recipe, slot, portion)
                                    },
                                    onCreateRecipe = viewModel::saveRecipe,
                                    onDeleteRecipe = viewModel::deleteRecipe
                                )
                            }
                        }
                    }

                item { MealPrepBatchSplitterCard(onOpenSplitter = { showBatchSplitterDialog = true }) }
            }

                3 -> {
                    item { WeeklyPlan(state, records, viewModel, activeMeal, dayBudget?.total,
                        effectiveExtraCarbsG, prefs.dietaryAlerts, onTab = { selectedSubTab = it }) }
                    item {
                        TextButton(onClick = aiController.onOpenMealPlanBuilder) {
                            Text(stringResource(R.string.fu_tomorrow))
                        }
                    }
                }

                4 -> {
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Box(modifier = Modifier.padding(top = 16.dp)) {
                                GroceryListSheet(
                                    items = groceryItems,
                                    onAddItem = viewModel::addGroceryItem,
                                    onToggleChecked = viewModel::toggleGroceryItem,
                                    onDeleteItem = viewModel::deleteGroceryItem,
                                    onClearChecked = viewModel::clearCheckedGroceries,
                                    onAutoGenerate = viewModel::autoGenerateGroceries
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    LaunchedEffect(openMealSearch) {
        if (openMealSearch) {
            selectedSubTab = 0
            searchTargetSlot = MealSlotSelector.resolveInitialSlot(
                userSelectedSlot = lastSelectedMealSlot, selectedDateKey = state.dateKey
            )
            showSearchSheet = true
            consumeMealSearch()
        }
    }
    LaunchedEffect(quickEntry) {
        if (quickEntry) {
            selectedSubTab = 0
            viewModel.clearBarcodeState()
            scannerTargetSlot = MealSlotSelector.resolveInitialSlot(
                explicitSlot = null, userSelectedSlot = lastSelectedMealSlot, selectedDateKey = state.dateKey
            )
            consumeQuickEntry()
        }
    }
    val inspectingSearch = showSearchSheet && scannerTargetSlot != null
    val resultsScroll = androidx.compose.runtime.key(searchQuery, showSearchSheet) { rememberLazyListState() }
    if (showSearchSheet && !inspectingSearch && manualAddSlot == null) {
        val resolvedSearchSlot = searchTargetSlot ?: MealSlotSelector.resolveInitialSlot(
            explicitSlot = null,
            userSelectedSlot = lastSelectedMealSlot,
            selectedDateKey = state.dateKey
        )
        ModalBottomSheet(
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            onDismissRequest = {
                showSearchSheet = false
                searchTargetSlot = null
            },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fu_date, state.dateKey, resolvedSearchSlot.label), Modifier.weight(1f))
                TextButton({ showSearchSheet = false; searchTargetSlot = null }, Modifier.testTag("close_add_food")) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
            val recent by viewModel.recentFoods.collectAsStateWithLifecycle()
            FoodDatabaseSearchSheet(
                onManual = {
                    manualName = searchQuery.trim()
                    manualAddSlot = resolvedSearchSlot
                },
                onScan = {
                    viewModel.clearBarcodeState()
                    scannerTargetSlot = resolvedSearchSlot
                },
                localFoods = recent,
                favorites = favoriteFoods,
                repeatFood = { food ->
                    viewModel.repeatFood(food, state.dateKey, resolvedSearchSlot)
                    showSearchSheet = false
                },
                repeatFavorite = { food ->
                    viewModel.logFavoriteFood(food, resolvedSearchSlot)
                    showSearchSheet = false
                },
                searchState = searchState,
                initialMealSlot = resolvedSearchSlot,
                onMealSlotChanged = { chosen ->
                    searchTargetSlot = chosen
                    lastSelectedMealSlot = chosen
                },
                query = searchQuery,
                onQueryChange = viewModel::updateSearchQuery,
                onSearch = viewModel::searchFoods,
                resultState = resultsScroll,
                onInspectProduct = { product, chosenSlot ->
                    searchTargetSlot = chosenSlot
                    lastSelectedMealSlot = chosenSlot
                    onClearBarcodeAi()
                    viewModel.inspectSearchResult(product)
                    scannerTargetSlot = chosenSlot
                }
            )
        }
    }

    if (showQuickAddDialog) {
        var unknown by remember { mutableStateOf<String?>(null) }
        QuickAddCaloriesDialog(
            dateKey = state.dateKey,
            initialMealSlot = MealSlotSelector.resolveInitialSlot(
                explicitSlot = null,
                userSelectedSlot = lastSelectedMealSlot,
                selectedDateKey = state.dateKey
            ),
            onEvidence = { unknown = it },
            onDismiss = { showQuickAddDialog = false },
            onQuickAdd = { slot, kcal, p, c, f ->
                lastSelectedMealSlot = slot
                viewModel.logFood(
                    mealSlot = slot,
                    name = "Quick Add Calories",
                    brand = "Quick Entry",
                    servingGrams = 0.0,
                    calories = kcal,
                    proteinG = p,
                    carbsG = c,
                    fatG = f,
                    missingFields = unknown,
                    servingType = FoodServingType.CALORIE_ONLY
                )
                showQuickAddDialog = false
            }
        )
    }

    if (showDescribeMealSheet) {
        DescribeMealBottomSheet(
            initialSlot = activeMeal,
            onLogItems = { slot, items ->
                lastSelectedMealSlot = slot
                items.forEach { item ->
                    val scale = item.servingGrams / 100.0
                    val food = item.matchedFood
                    viewModel.logFood(
                        mealSlot = slot,
                        name = food.name,
                        servingGrams = item.servingGrams,
                        calories = item.calories,
                        proteinG = item.proteinG,
                        carbsG = item.carbsG,
                        fatG = item.fatG,
                        fiberG = item.fiberG,
                        vitaminCMg = (food.vitaminCMgPer100g ?: 0.0) * scale,
                        calciumMg = (food.calciumMgPer100g ?: 0.0) * scale,
                        ironMg = (food.ironMgPer100g ?: 0.0) * scale,
                        potassiumMg = (food.potassiumMgPer100g ?: 0.0) * scale,
                        magnesiumMg = (food.magnesiumMgPer100g ?: 0.0) * scale,
                        healthScore = app.rynpace.github.data.nutrition.FoodQualityAndMicrosEngine.scorePackagedOrWholeFood(
                            novaGroup = 1,
                            additivesCount = 0,
                            fiberPer100g = food.fiberPer100g ?: 0.0,
                            proteinPer100g = food.proteinPer100g
                        )
                    )
                }
            },
            onDismiss = { showDescribeMealSheet = false }
        )
    }

    if (showNutritionLabSheet) {
        val multiDayLogs = recentFoodLogs56d.ifEmpty { state.foodLogs }
        val dailyTotals = multiDayLogs
            .groupBy { it.dateKey }
            .entries
            .sortedByDescending { it.key }
            .take(14)
            .map { (_, dayItems) -> dayItems.sumOf { it.calories } }
            .filter { it > 0.0 }
        val avgIntake = if (dailyTotals.isNotEmpty()) {
            dailyTotals.average().toInt()
        } else {
            state.consumedCalories.toInt().takeIf { it > 0 } ?: state.profile.calorieTarget
        }
        val estTdee = adaptiveTdee.estimatedTdeeKcal.takeIf { it > 0 } ?: state.profile.calorieTarget
        NutritionIntelligenceLabSheet(
            recentLogs = multiDayLogs,
            workoutSessions = workoutSessions,
            avgDailyIntakeKcal = avgIntake,
            estimatedTdeeKcal = estTdee,
            onDismiss = { showNutritionLabSheet = false }
        )
    }

    scannerTargetSlot?.let { targetSlot ->
        val foundBarcode = (barcodeState as? BarcodeLookupState.Found)?.product?.barcode
        val matchesAdvice = foundBarcode != null && foundBarcode == barcodeAiBarcode
        val remainingKcal = dayBudget?.remaining?.takeIf { state.foodLogs.all { food -> food.hasEnergy } }
        val remainingProteinG: Int? = if (state.hasConfiguredTargets && state.foodLogs.none { it.incompleteNutrition }) {
            (state.profile.proteinTargetG - state.consumedProteinG).toInt().coerceAtLeast(0)
        } else null
        BarcodeScannerDialog(
            returningToSearch = inspectingSearch,
            initialMealSlot = targetSlot,
            lookupState = barcodeState,
            onSlotChange = { chosen ->
                scannerTargetSlot = chosen
                lastSelectedMealSlot = chosen
                if (inspectingSearch) searchTargetSlot = chosen
            },
            portions = portions,
            labelActions = {
                Text(stringResource(R.string.fu_date, state.dateKey, targetSlot.label))
                LabelReview(barcodeState, records, viewModel, onClearBarcodeAi)
            },
            scanHistory = state.scanHistory,
            dietaryAlerts = prefs.dietaryAlerts,
            isAnalyzingBarcodeAi = matchesAdvice && isAnalyzingBarcodeAi,
            barcodeAiAdvice = if (matchesAdvice) barcodeAiAdvice else null,
            barcodeAiError = if (matchesAdvice) barcodeAiError else null,
            onAskBarcodeAi = { product ->
                onAskBarcodeAi(product, remainingKcal, remainingProteinG)
            },
            onBarcodeDetected = { code ->
                onClearBarcodeAi()
                viewModel.lookupBarcode(code)
            },
            onSelectAlternative = { alt ->
                onClearBarcodeAi()
                viewModel.inspectSearchResult(alt)
            },
            onResetLookup = {
                if (inspectingSearch) scannerTargetSlot = null
                onClearBarcodeAi()
                viewModel.clearBarcodeState()
            },
            onLogScannedProduct = { chosenSlot, product, grams ->
                lastSelectedMealSlot = chosenSlot
                if (scannerTargetSlot == null) return@BarcodeScannerDialog
                if (inspectingSearch) {
                    showSearchSheet = false
                    searchTargetSlot = null
                    viewModel.clearFoodSearch()
                }
                portions.removeState(product.barcode)
                viewModel.logScannedProduct(chosenSlot, product, grams)
                onClearBarcodeAi()
                viewModel.clearBarcodeState()
                scannerTargetSlot = null
            },
            onOpenManualFoodEntry = {
                val target = targetSlot
                onClearBarcodeAi()
                viewModel.clearBarcodeState()
                scannerTargetSlot = null
                manualAddSlot = target
            },
            onDismiss = {
                onClearBarcodeAi()
                viewModel.clearBarcodeState()
                scannerTargetSlot = null
            }
        )
    }

    // #9 & Audit 22 Copy Overlap Confirmation Dialog with localized source/destination dates
    pendingCopyPreview?.let { preview ->
        val headerLine = NutritionCopyDateHelper.overlapPromptHeader(
            fromDateKey = preview.fromDateKey,
            toDateKey = preview.toDateKey,
            mealSlot = preview.mealSlot
        )
        val overlapLine = NutritionCopyDateHelper.overlapTargetCountLine(
            toDateKey = preview.toDateKey,
            overlapCount = preview.overlappingItems.size
        )
        AlertDialog(
            onDismissRequest = viewModel::dismissPendingCopy,
            title = { Text(stringResource(if (preview.overlappingItems.isEmpty()) R.string.ux_copy_review else R.string.ui_overlapping_meals_found)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (preview.overlappingItems.isEmpty()) pluralStringResource(
                            R.plurals.ux_copy_day,
                            preview.sourceItems.size,
                            preview.sourceItems.size,
                            preview.fromDateKey,
                            preview.toDateKey
                        ) else headerLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("copy_overlap_header_text")
                    )
                    Text(preview.sourceItems.take(5).joinToString(", ") { it.name })
                    if (preview.overlappingItems.isNotEmpty()) Text(
                        text = pluralStringResource(R.plurals.feature_copy_items, preview.newItems.size, preview.newItems.size, overlapLine),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    if (preview.overlappingItems.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.feature_already_logged, preview.overlappingItems.take(4).joinToString(", ") { it.name }),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (preview.newItems.isNotEmpty() && preview.overlappingItems.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { viewModel.confirmPendingCopy(includeOverlapping = true) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("copy_overlap_include_all_button")
                        ) {
                            Text(stringResource(R.string.feature_copy_all, preview.sourceItems.size))
                        }
                    }
                }
            },
            confirmButton = {
                if (preview.newItems.isNotEmpty()) {
                    Button(
                        onClick = { viewModel.confirmPendingCopy(includeOverlapping = false) },
                        modifier = Modifier.testTag("copy_overlap_only_new_button")
                    ) {
                        Text(stringResource(R.string.feature_copy_new, preview.newItems.size))
                    }
                } else {
                    Button(
                        onClick = { viewModel.confirmPendingCopy(includeOverlapping = true) },
                        modifier = Modifier.testTag("copy_overlap_include_all_button")
                    ) {
                        Text(stringResource(R.string.feature_copy_again, preview.sourceItems.size))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissPendingCopy,
                    modifier = Modifier.testTag("copy_overlap_cancel_button")
                ) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    state.foodLogs.find { it.id == organizeId }?.let { row ->
        OrganizeFood(row, state.foodLogs, favoriteFoods, viewModel) { organizeId = null }
    }

    state.foodLogs.find { it.id == editingId }?.let { foodToEdit ->
        var editedMissing = foodToEdit.missingFields
        EditFoodServingDialog(
            onEvidence = { editedMissing = it },
            food = foodToEdit,
            onDismiss = { editingId = null },
            onConfirm = { newGrams ->
                viewModel.updateFoodServing(foodToEdit, newGrams)
                editingId = null
            },
            onConfirmDirectTotals = { kcal, p, c, f, assignedGrams ->
                viewModel.updateCalorieOnlyFood(
                    food = foodToEdit,
                    calories = kcal,
                    proteinG = p,
                    carbsG = c,
                    fatG = f,
                    assignedWeightGrams = assignedGrams, missing = editedMissing
                )
                editingId = null
            }
        )
    }

    manualAddSlot?.let { targetSlot ->
        var missing: String? = null
        AddManualFoodDialog(
            initialName = manualName, slot = targetSlot,
            dateKey = state.dateKey,
            onEvidence = { missing = it },
            onDismiss = { manualAddSlot = null; manualName = "" },
            onSave = { name, grams, kcal, p, c, f, fiber, sugar, sodium ->
                manualName = ""
                lastSelectedMealSlot = targetSlot
                showSearchSheet = false
                viewModel.logFood(
                    mealSlot = targetSlot,
                    name = name,
                    servingGrams = grams,
                    calories = kcal,
                    proteinG = p,
                    carbsG = c,
                    fatG = f,
                    fiberG = fiber,
                    sugarG = sugar,
                    servingType = if (grams == 0.0) app.rynpace.github.data.local.FoodServingType.CALORIE_ONLY
                        else app.rynpace.github.data.local.FoodServingType.MEASURED_GRAMS,
                    sodiumMg = sodium, missingFields = missing, dateKey = state.dateKey
                )
                manualAddSlot = null
            }
        )
    }

    if (showBatchSplitterDialog) {
        MealPrepBatchSplitterDialog(
            initialSlot = activeMeal,
            onDismiss = { showBatchSplitterDialog = false },
            onConfirm = { name, kcal, p, c, f, split, slot, saveRec, ings, addGroc, grams ->
                viewModel.logMealPrepBatchPortion(
                    recipeName = name,
                    totalCalories = kcal,
                    totalProteinG = p,
                    totalCarbsG = c,
                    totalFatG = f,
                    servingsSplit = split,
                    mealSlot = slot,
                    saveAsRecipe = saveRec,
                    ingredientsCsv = ings,
                    addIngredientsToGrocery = addGroc,
                    totalGrams = grams
                )
                showBatchSplitterDialog = false
            }
        )
    }
}

@Composable
private fun HydrationTrackerCard(
    state: NutritionUiState,
    waterUnit: WaterUnit,
    onAddWater: (Int) -> Unit,
    onDeleteWater: (Long) -> Unit
) {
    val targetMl = state.profile.waterTargetMl.takeIf { state.hasConfiguredTargets && it > 0 }
    val progress = targetMl?.let { (state.totalWaterMl.toFloat() / it).coerceIn(0f, 1f) }
    val quickSteps = UnitFormatters.waterQuickStepsMl(waterUnit)

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(HydrationSkyContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.WaterDrop,
                            contentDescription = stringResource(R.string.a11y_hydration),
                            tint = HydrationSky,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(stringResource(R.string.ui_hydration), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            text = if (targetMl == null) stringResource(R.string.ui_no_target_set)
                            else stringResource(R.string.feature_water_goal, UnitFormatters.formatWater(targetMl, waterUnit)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = UnitFormatters.formatWater(state.totalWaterMl, waterUnit),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = HydrationSky
                )
            }

            if (progress != null) LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = HydrationSky,
                trackColor = HydrationSkyContainer
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickSteps.forEach { (ml, label) ->
                    FilledTonalButton(
                        onClick = { onAddWater(ml) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("add_water_$ml"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (state.hydrationLogs.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.hydrationLogs, key = { it.id }) { log ->
                        Surface(
                            modifier = Modifier.clickable(onClick = confirmRemoval(log.id, stringResource(R.string.tracking_water_item, log.amountMl, log.timeLabel)) {
                                onDeleteWater(log.id)
                            }),
                            shape = RoundedCornerShape(10.dp),
                            color = HydrationSkyContainer.copy(alpha = 0.6f)
                        ) {
                            Text(
                                text = stringResource(R.string.feature_water_history, UnitFormatters.formatWater(log.amountMl, waterUnit), log.timeLabel),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteFoodsQuickLogCard(
    favorites: List<FavoriteFoodEntity>,
    selectedSlot: MealSlot,
    onSelectSlot: (MealSlot) -> Unit,
    onLogFavorite: (FavoriteFoodEntity) -> Unit,
    onRemoveFavorite: (Long) -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = CarbsAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.ui_1_tap_favorite_foods),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(MealSlot.entries) { slot ->
                    FilterChip(
                        selected = selectedSlot == slot,
                        onClick = { onSelectSlot(slot) },
                        label = { Text(stringResource(slot.labelRes()), style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(favorites, key = { "fav_${it.id}" }) { fav ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable { onLogFavorite(fav) }
                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
                                .testTag("favorite_food_chip_${fav.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column {
                                Text(
                                    text = fav.name,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = stringResource(R.string.feature_favorite_details, fav.calories.toInt(), fav.proteinG.toInt()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onRemoveFavorite(fav.id) }) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = stringResource(R.string.a11y_remove_from_favorites, fav.name),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
