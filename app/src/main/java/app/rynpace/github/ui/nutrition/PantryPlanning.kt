package app.rynpace.github.ui.nutrition

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import app.rynpace.github.data.network.ScannedFoodProduct
import java.time.LocalDate
import java.util.UUID

@Composable
internal fun PantryControls(items: List<PantryItem>, vm: NutritionViewModel) {
    var show by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<PantryItem?>(null) }
    var removing by remember { mutableStateOf<PantryItem?>(null) }
    val last by vm.fuel.canUndoShopping.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    OutlinedButton({ expanded = !expanded }, Modifier.fillMaxWidth().testTag("pantry_toggle")) {
        Text("My pantry · ${items.size} items")
    }
    if (last.isNotEmpty()) TextButton({ vm.changeFuel { undoShopping() } }) {
        Text("Undo latest shopping changes")
    }
    if (expanded) {
        Text("Only matching names and units reduce your personal shopping list. Quantities stay here until you edit them.")
        items.forEach { row ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${row.name} · ${ShoppingLine(row.name,row.unit,row.amount).quantity}", Modifier.weight(1f))
                TextButton({ edit = row; show = true }) { Text("Edit") }
                TextButton({ removing = row }) { Text("Remove") }
            }
        }
        Button({ edit = null; show = true }, Modifier.testTag("stock_add")) { Text("Add ingredient") }
    }
    removing?.let { row ->
        FuelDialog("Remove ${row.name}?", "Remove", true, { removing = null }, {
            removing = null
            vm.changeFuel { updateStock(row, null) }
        }) { Text("This only changes your pantry.") }
    }
    if (show) {
        val previous = edit
        var name by remember { mutableStateOf(previous?.name.orEmpty()) }
        var raw by remember { mutableStateOf(previous?.amount?.toString().orEmpty()) }
        var unit by remember { mutableStateOf(previous?.unit ?: "g") }
        val id = remember { previous?.id ?: "stock:${UUID.randomUUID()}" }
        val candidate = runCatching { PantryItem(id, name.trim().replace(Regex("\\s+"), " "), unit,
            raw.replace(',', '.').toDouble()) }.getOrNull()
        val duplicate = items.any { it.id != id && it.identity == candidate?.identity }
        FuelDialog("Pantry ingredient", "Save", candidate != null && !duplicate, { show = false }, {
            show = false
            if (candidate != null) vm.changeFuel { updateStock(previous, candidate) }
        }) {
            OutlinedTextField(name, { name = it }, label = { Text("Ingredient name") }, singleLine = true)
            OutlinedTextField(raw, { raw = it }, label = { Text("Amount on hand") }, singleLine = true)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PantryItem.units.forEach { value ->
                    FilterChip(unit == value, { unit = value }, { Text(value) })
                }
            }
            if (duplicate) Text("Already in your pantry. Edit the existing quantity.")
            else if (candidate == null) Text("Enter one name and a positive amount of at least 0.001.")
        }
    }
}

internal data class MealFit(val recipe: SavedRecipeEntity, val portion: Double, val covered: Int,
    val needs: List<ShoppingLine>)

internal fun suggestMeals(state: NutritionUiState, dayKcal: Int?, extraCarbs: Int,
    alerts: Set<String>, stock: List<PantryItem>): List<MealFit> {
    if (!state.hasConfiguredTargets || dayKcal == null || state.foodLogs.any { it.incompleteNutrition }) return emptyList()
    val remaining = listOf(dayKcal - state.foodLogs.sumOf { it.calories },
        state.profile.proteinTargetG - state.consumedProteinG,
        state.profile.carbsTargetG + extraCarbs - state.consumedCarbsG,
        state.profile.fatTargetG - state.consumedFatG)
    if (remaining.first() <= 0 || remaining.any { !it.isFinite() || it < 0 }) return emptyList()
    val day = runCatching { LocalDate.parse(state.dateKey) }.getOrElse { LocalDate.now() }
    return state.savedRecipes.mapNotNull { recipe ->
        val nutrients = listOf(recipe.caloriesPerServing, recipe.proteinPerServingG, recipe.carbsPerServingG, recipe.fatPerServingG)
        if (recipe.servings <= 0 || recipe.ingredientsSummary.isBlank() || nutrients.any { !it.isFinite() || it < 0 } ||
            nutrients.first() <= 0 || nutrients.drop(1).all { it == 0.0 } || recipe.servingGrams !in 0.01..100000.0) return@mapNotNull null
        if (alerts.isNotEmpty()) {
            val factor = 100.0 / recipe.servingGrams
            val label = ScannedFoodProduct("",recipe.name,"",recipe.servingGrams,
                nutrients[0]*factor, nutrients[1]*factor, nutrients[2]*factor, nutrients[3]*factor,
                ingredientsText = recipe.ingredientsSummary, sugarPer100g = recipe.sugarPerServingG * factor,
                sodiumMgPer100g = recipe.sodiumPerServingMg * factor,
                measuredSugarPer100g = recipe.sugarPerServingG.takeIf { it > 0 }?.times(factor),
                measuredSodiumMgPer100g = recipe.sodiumPerServingMg.takeIf { it > 0 }?.times(factor))
            if (DietaryAlertEvaluator.evaluate(label, alerts).isNotEmpty()) return@mapNotNull null
        }
        val portion = listOf(1.0,0.75,0.5,0.25).firstOrNull { size ->
            nutrients.indices.all { i -> nutrients[i] * size <= remaining[i] }
        } ?: return@mapNotNull null
        val plan = runCatching { PlannedMeal(day, MealSlot.LUNCH, recipe, portion, MealRepeat.ONCE) }
            .getOrNull() ?: return@mapNotNull null
        val all = weeklyShopping(listOf(plan), day)
        if (all.isEmpty()) return@mapNotNull null
        val needs = stillNeeded(all, stock)
        MealFit(recipe, portion, all.size - needs.size, needs)
    }.sortedWith(compareBy<MealFit> { it.needs.size }.thenByDescending { it.covered }
        .thenByDescending { it.portion }.thenBy { it.recipe.name }).take(3)
}

@Composable
internal fun PantryIdeas(state: NutritionUiState, dayKcal: Int?, extraCarbs: Int, alerts: Set<String>,
    stock: List<PantryItem>, initial: MealSlot, vm: NutritionViewModel) {
    var expanded by remember { mutableStateOf(false) }
    var selected by remember(state.dateKey) { mutableStateOf<MealFit?>(null) }
    var slot by remember(initial) { mutableStateOf(initial) }
    OutlinedButton({ expanded = !expanded }, Modifier.fillMaxWidth().testTag("pantry_ideas")) {
        Text("Meal suggestions · ${state.dateKey}")
    }
    if (!expanded) return
    val ideas = remember(state, dayKcal, extraCarbs, alerts, stock) {
        suggestMeals(state, dayKcal, extraCarbs, alerts, stock)
    }
    if (!state.hasConfiguredTargets) Text("Set nutrition goals for portion suggestions. You can still choose any saved recipe.")
    else if (ideas.isEmpty()) Text("No saved portion fits the remaining targets and dietary filters. Try manual logging.")
    else Text("Based on saved nutrition and pantry quantities. Check ingredients and allergens before eating.")
    ideas.forEach { fit ->
        val r = fit.recipe
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(r.name, style = MaterialTheme.typography.titleMedium)
                Text("${fit.portion} serving · ${(fit.portion * r.caloriesPerServing).prettyAmount()} kcal · ${fit.covered} ingredients covered")
                Text("Still needed · " + if (fit.needs.isEmpty()) "nothing" else fit.needs.joinToString { "${it.name} ${it.quantity}" })
                TextButton({ selected = fit }) { Text("Review and log") }
            }
        }
    }
    selected?.let { fit ->
        val r = fit.recipe
        val current = fit in ideas
        FuelDialog("Log ${r.name}?", "Log to ${slot.label}", current, { selected = null }, {
            if (selected != null && current) {
                selected = null
                vm.logSavedRecipe(r,slot,fit.portion)
            }
        }) {
            Text("${state.dateKey} · ${fit.portion} serving")
            Text("Protein ${(r.proteinPerServingG*fit.portion).prettyAmount()} g · Carbs ${(r.carbsPerServingG*fit.portion).prettyAmount()} g · Fat ${(r.fatPerServingG*fit.portion).prettyAmount()} g")
            Text(r.ingredientsSummary)
            if (!current) Text("Your plan changed. Review the suggestions again.")
            MealSlot.entries.forEach { value ->
                FilterChip(value == slot, { slot = value }, { Text(value.label) })
            }
        }
    }
}
