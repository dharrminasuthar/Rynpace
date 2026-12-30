@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.rynpace.github.ui.nutrition
import app.rynpace.github.data.local.hasEnergy

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.R
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import java.time.LocalDate

import java.time.format.DateTimeFormatter

@Composable
internal fun WeeklyPlan(state: NutritionUiState, records: List<FuelRecordEntity>, vm: NutritionViewModel,
    activeMeal: MealSlot, dayKcal: Int?, extraCarbs: Int, alerts: Set<String>, onTab: (Int) -> Unit) {
    val stock = remember(records) { records.pantry() }
    val day = runCatching { LocalDate.parse(state.dateKey) }.getOrElse { LocalDate.now() }
    val monday = day.minusDays(day.dayOfWeek.value - 1L)
    val plans = remember(records) { records.filter { it.recordKey.startsWith("plan:") }.map(PlannedMeal::read) }
    val week = remember(monday) { (0L..6L).map(monday::plusDays) }
    val recents by vm.recentFoods.collectAsStateWithLifecycle()
    var add by rememberSaveable { mutableStateOf(false) }
    var showPlanBuilder by rememberSaveable { mutableStateOf(false) }
    val groceries by vm.groceryItems.collectAsStateWithLifecycle()
    var cart by remember(monday) { mutableStateOf<Pair<List<ShoppingLine>, List<GroceryChange>>?>(null) }
    var remove by remember { mutableStateOf<PlannedMeal?>(null) }
    var confirm by remember { mutableStateOf<PlannedMeal?>(null) }
    val appliedMsg = stringResource(R.string.plan_builder_applied)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(
            onClick = { showPlanBuilder = true },
            modifier = Modifier.fillMaxWidth().testTag("fuel_open_plan_builder")
        ) {
            Text(stringResource(R.string.plan_builder_open_cta))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { vm.selectDate(day.minusWeeks(1).toString()) }) { Text("−7 d") }
            TextButton(onClick = vm::resetToToday) { Text(day.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy"))) }
            TextButton(onClick = { vm.selectDate(day.plusWeeks(1).toString()) }) { Text("+7 d") }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            week.forEach { date ->
                val count = plans.count { it.due(date) && it.progress(date) == MealProgress.PLANNED }
                Surface({ vm.selectDate(date.toString()) }, shape = RoundedCornerShape(17.dp),
                    color = if (date == day) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.widthIn(min = 48.dp).padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(date.format(DateTimeFormatter.ofPattern("EEE")), style = MaterialTheme.typography.labelMedium)
                        Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge)
                        Text(if (count == 0) "–" else "×$count", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Text("Planned meals", style = MaterialTheme.typography.headlineSmall)
        Text("Only confirmed portions count toward your diary. The week shows meals left to prepare.",
            style = MaterialTheme.typography.bodyMedium)
        val daily = plans.filter { it.due(day) }.sortedBy { it.slot }
        daily.forEach { plan ->
            val entry = plan.entry(day)
            val status = plan.progress(day)
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${plan.slot.label} · ${plan.repeat.label()} · ${status.name.lowercase()}",
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                Text(entry.name, style = MaterialTheme.typography.titleMedium)
                Text(if (entry.hasEnergy) "${entry.calories.prettyAmount()} kcal" else "Energy unknown")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (status == MealProgress.PLANNED) {
                            Button(onClick = { confirm = plan }, enabled = !day.isAfter(LocalDate.now())) { Text("Log portion") }
                            TextButton(onClick = { vm.changeFuel { decide(plan, day, MealProgress.SKIPPED) } }) { Text("Skip") }
                        }
                        TextButton(onClick = { remove = plan }) { Text("Remove plan") }
                    }
                }
            }
        }
        if (daily.isEmpty()) Text("No meals planned for this day.")
        Button(onClick = { add = true },
            modifier = Modifier.fillMaxWidth().testTag("plan_add")) {
            Text("Add planned food")
        }
        OutlinedButton(onClick = {
            val needed = stillNeeded(weeklyShopping(plans, monday), stock)
            cart = needed to weeklyGroceryChanges(monday, needed, groceries)
        }, modifier = Modifier.fillMaxWidth()) {
            Text("Preview weekly shopping")
        }
        PantryControls(stock, vm)
        PantryIdeas(state, dayKcal, extraCarbs, alerts, stock, activeMeal, vm)
    }
    if (showPlanBuilder) {
        val profile = state.profile
        val goal = FitnessGoal.fromKey(profile.goalType)
        val targetKcal = profile.calorieTarget.takeIf { it > 0 } ?: 2200
        val targets = CalculatedNutritionTargets(
            bmrKcal = (targetKcal * 0.78).toInt().coerceAtLeast(1200),
            tdeeKcal = targetKcal,
            targetCalories = targetKcal,
            proteinG = profile.proteinTargetG.takeIf { it > 0 } ?: 150,
            carbsG = profile.carbsTargetG.takeIf { it > 0 } ?: 240,
            fatG = profile.fatTargetG.takeIf { it > 0 } ?: 68,
            waterMl = profile.waterTargetMl.takeIf { it > 0 } ?: 2500
        )
        app.rynpace.github.ui.settings.UnifiedPlanBuilderDialog(
            initialGoal = goal,
            targets = targets,
            onDismiss = { showPlanBuilder = false },
            onApply = { generated ->
                showPlanBuilder = false
                vm.applyUnifiedPlan(generated, appliedMsg)
            }
        )
    }
    if (add) ScheduleMeal(day, state.savedRecipes, recents, activeMeal, dismiss = { add = false }) { plan ->
        vm.changeFuel { schedule(plan) }
        add = false
    }
    confirm?.let { plan ->
        FuelDialog("Log ${plan.recipe.name}?", "Confirm portion", true, { confirm = null }, {
            confirm = null
            vm.changeFuel { decide(plan, day, MealProgress.EATEN) }
        }) {
            val row = plan.entry(day)
            Text("$day · ${plan.slot.label} · " + if (row.hasEnergy) "${row.calories.prettyAmount()} kcal" else "Energy unknown")
            if (row.servingGrams > 0) Text("${row.servingGrams.prettyAmount()} g cooked")
        }
    }
    remove?.let { plan ->
        FuelDialog("Remove this plan?", "Remove", true, { remove = null }, {
            remove = null
            vm.changeFuel { stop(plan) }
        }) { Text("This removes the entire schedule for ${plan.recipe.name}. Logged meals stay in your diary.") }
    }
    cart?.let { (lines, changes) ->
        FuelDialog("Shopping list preview", "Apply changes", changes.isNotEmpty(), { cart = null }, {
            cart = null
            vm.changeFuel { shop(monday, lines, changes); onTab(4) }
        }) {
            Text("$monday – ${week.last()} · pending meals only")
            Text("Only this week’s generated items change. Checked, manual and family items stay as they are.")
            val original = weeklyShopping(plans, monday)
            if (original.isEmpty()) Text("No pending ingredients for this week.")
            else if (lines.isEmpty()) Text("Your pantry covers every measured ingredient.")
            else if (original != lines) Text("Pantry amounts have been deducted from this preview. Your stock is unchanged.")
            if (changes.isEmpty()) Text("Your list is up to date.")
            changes.forEach { Text(it.description) }
        }
    }
}

private fun MealRepeat.label() = when (this) {
    MealRepeat.ONCE -> "Once"
    MealRepeat.WEEKDAYS -> "Weekdays"
    MealRepeat.WEEKLY -> "Weekly"
}

@Composable
private fun ScheduleMeal(day: LocalDate, recipes: List<SavedRecipeEntity>,
    recents: List<app.rynpace.github.data.local.FoodLogEntity>, initial: MealSlot,
    dismiss: () -> Unit, save: (PlannedMeal) -> Unit) {
    var slot by rememberSaveable { mutableStateOf(initial) }
    var id by rememberSaveable { mutableStateOf(recipes.firstOrNull()?.id) }
    var repeat by rememberSaveable { mutableStateOf(MealRepeat.ONCE) }
    var amount by rememberSaveable { mutableStateOf("1") }
    var mode by rememberSaveable { mutableStateOf(if (recipes.isNotEmpty()) "Recipe" else if (recents.isEmpty()) "Note" else "Recent") }
    var selected by rememberSaveable { mutableStateOf(recents.firstOrNull()?.id) }
    var note by rememberSaveable { mutableStateOf("") }
    val recent = recents.firstOrNull { it.id == selected }
    val recipe = when (mode) {
        "Recent" -> recent?.let {
            SavedRecipeEntity(name = it.name, servingGrams = it.servingGrams, caloriesPerServing = it.calories,
                proteinPerServingG = it.proteinG, carbsPerServingG = it.carbsG, fatPerServingG = it.fatG,
                fiberPerServingG = it.fiberG, sugarPerServingG = it.sugarG, sodiumPerServingMg = it.sodiumMg)
        }
        "Note" -> note.trim().takeIf { it.isNotBlank() }?.let {
            SavedRecipeEntity(name = it, servingGrams = 0.0, caloriesPerServing = 0.0, proteinPerServingG = 0.0,
                carbsPerServingG = 0.0, fatPerServingG = 0.0)
        }
        else -> recipes.find { it.id == id }
    }
    val missing = when (mode) {
        "Note" -> app.rynpace.github.data.local.editedFields(missingManualFields("", "", ""), "", "", "", "")
        "Recent" -> recent?.missingFields
        else -> null
    }
    val portions = amount.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.01..100.0 }
    val plan = remember(day, recipe, slot, portions, repeat, missing) {
        if (recipe == null || portions == null) null else runCatching {
            PlannedMeal(day, slot, recipe, portions, repeat, missingFields = missing)
        }.getOrNull()
    }
    FuelDialog("Plan a meal", "Schedule", plan != null, dismiss, { plan?.let(save) }) {
        Text("Starting $day")
        FuelChoices(MealSlot.entries, slot, { it.label }) { slot = it }
        FuelChoices(MealRepeat.entries, repeat, { it.label() }) { repeat = it }
        FuelChoices(listOfNotNull("Note", "Recent".takeIf { recents.isNotEmpty() }, "Recipe".takeIf { recipes.isNotEmpty() }), mode, { it }) { mode = it }
        when (mode) {
            "Note" -> FuelField("Planned food", note) { note = it.take(140) }
            "Recent" -> FuelChoices(recents, recent, { it.name }) { selected = it.id }
            else -> FuelChoices(recipes, recipe, { it.name }) { id = it.id }
        }
        FuelField("Servings", amount, true) { amount = it }
        if (plan != null) {
            val entry = plan.entry(day)
            Text(if (entry.hasEnergy) "${entry.calories.prettyAmount()} kcal" else "Energy unknown")
            if (mode == "Recipe") Text("Batch yield · ${plan.recipe.servings} servings")
            if (!plan.due(day)) Text("This schedule begins on Monday.")
        }
    }
}

/**
 * Compact 1-tap strip shown inside Fuel -> Diary when the user has unlogged planned
 * meals due on the selected date (never shown when empty or for future dates).
 */
@Composable
internal fun PlannedMealsTodayStrip(
    dateKey: String,
    records: List<FuelRecordEntity>,
    vm: NutritionViewModel,
    onOpenPlanTab: () -> Unit
) {
    val day = remember(dateKey) { runCatching { LocalDate.parse(dateKey) }.getOrElse { LocalDate.now() } }
    if (day.isAfter(LocalDate.now())) return
    val duePlans = remember(records, day) {
        records
            .filter { it.recordKey.startsWith("plan:") }
            .mapNotNull { runCatching { PlannedMeal.read(it) }.getOrNull() }
            .filter { it.due(day) && it.progress(day) == MealProgress.PLANNED }
            .sortedBy { it.slot }
    }
    if (duePlans.isEmpty()) return

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fuel_planned_today_strip")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.fuel_planned_today_heading),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(onClick = onOpenPlanTab) {
                    Text(stringResource(R.string.fu_plan))
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                duePlans.forEach { plan ->
                    val entry = plan.entry(day)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = plan.slot.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1
                                )
                                if (entry.hasEnergy) {
                                    Text(
                                        text = "${entry.calories.prettyAmount()} kcal · ${entry.proteinG.prettyAmount()}g P",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = { vm.changeFuel { decide(plan, day, MealProgress.EATEN) } },
                                modifier = Modifier.testTag("fuel_quick_log_plan_${plan.slot.key.lowercase()}")
                            ) {
                                Text(stringResource(R.string.fuel_planned_today_log))
                            }
                        }
                    }
                }
            }
        }
    }
}

