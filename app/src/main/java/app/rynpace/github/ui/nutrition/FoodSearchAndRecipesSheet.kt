package app.rynpace.github.ui.nutrition

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.rynpace.github.ui.ScrollableFormDialog
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.SavedRecipeEntity
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.ui.components.FoodProductThumbnail

@Composable
fun FoodDatabaseSearchSheet(
    searchState: FoodSearchState,
    initialMealSlot: MealSlot = MealSlotSelector.resolveInitialSlot(),
    onMealSlotChanged: (MealSlot) -> Unit = {},
    query: String? = null,
    onQueryChange: ((String) -> Unit)? = null,
    onSearch: (String) -> Unit,
    resultState: LazyListState = rememberLazyListState(),
    onManual: (() -> Unit)? = null,
    onScan: (() -> Unit)? = null,
    localFoods: List<app.rynpace.github.data.local.FoodLogEntity> = emptyList(),
    favorites: List<app.rynpace.github.data.local.FavoriteFoodEntity> = emptyList(),
    repeatFood: (app.rynpace.github.data.local.FoodLogEntity) -> Unit = {},
    repeatFavorite: (app.rynpace.github.data.local.FavoriteFoodEntity) -> Unit = {},
    onInspectProduct: (ScannedFoodProduct, MealSlot) -> Unit
) {
    var localQuery by rememberSaveable {
        mutableStateOf((searchState as? FoodSearchState.Results)?.query.orEmpty())
    }
    val activeQuery = query ?: localQuery
    val updateQuery: (String) -> Unit = { updated ->
        if (onQueryChange != null) {
            onQueryChange(updated)
        } else {
            localQuery = updated
        }
    }
    var selectedSlot by rememberSaveable(initialMealSlot) { mutableStateOf(initialMealSlot) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Add food",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Search Open Food Facts for nutrition data and Rynpace score estimates.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text(
            text = "Logging into: ${selectedSlot.label}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("search_selected_meal_slot_label")
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MealSlot.entries) { slot ->
                FilterChip(
                    selected = selectedSlot == slot,
                    onClick = {
                        selectedSlot = slot
                        onMealSlotChanged(slot)
                    },
                    label = { Text(slot.label) },
                    modifier = Modifier.testTag("search_meal_slot_chip_${slot.key.lowercase()}")
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = activeQuery,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(activeQuery) }),
                onValueChange = updateQuery,
                placeholder = { Text("e.g. Greek yogurt, oats, chicken breast...") },
                singleLine = true,
                trailingIcon = if (activeQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { updateQuery("") },
                            modifier = Modifier.testTag("food_search_clear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search query"
                            )
                        }
                    }
                } else null,
                modifier = Modifier
                    .weight(1f)
                    .testTag("food_search_input"),
                shape = RoundedCornerShape(14.dp)
            )
            Button(
                onClick = { onSearch(activeQuery) },
                modifier = Modifier
                    .height(52.dp)
                    .testTag("food_search_submit"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Search, contentDescription = "Search foods")
            }
        }

        if (onScan != null && onManual != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onScan, Modifier.weight(1f).testTag("scan_barcode_button")) { Text("Scan barcode") }
                TextButton(onManual, Modifier.weight(1f).testTag("manual_food_button")) { Text("Enter manually") }
            }
        }
        val matches = localFoods.filter { it.name.contains(activeQuery.trim(), ignoreCase = true) }
        val saved = favorites.filter { it.name.contains(activeQuery.trim(), ignoreCase = true) }
        if (matches.isNotEmpty() || saved.isNotEmpty()) {
            Text("Log again · ${selectedSlot.label}", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(saved) { row ->
                    FilterChip(false, { repeatFavorite(row) }, { Text("★ ${row.name}") })
                }
                items(matches) { row ->
                    FilterChip(false, { repeatFood(row) }, { Text(row.name) })
                }
            }
        }

        // Audit 21: A blank query must never display an unrelated previous result list.
        val effectiveState = if (activeQuery.isBlank() && searchState is FoodSearchState.Results) {
            FoodSearchState.Idle
        } else {
            searchState
        }

        when (effectiveState) {
            FoodSearchState.Idle -> {
                Text(
                    text = "Search by brand or ingredient. You can also scan a barcode or save a food note.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(vertical = 16.dp)
                        .testTag("food_search_idle_hint")
                )
            }

            FoodSearchState.Loading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Searching Open Food Facts...", style = MaterialTheme.typography.bodyMedium)
                }
            }

            is FoodSearchState.Error -> {
                Text(
                    text = effectiveState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
                TextButton({ onSearch(activeQuery) }, Modifier.testTag("food_retry")) { Text("Retry search") }
            }

            is FoodSearchState.Results -> {
                Text(
                    text = "Results for \"${effectiveState.query}\" (${effectiveState.items.size})",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("food_search_results_header")
                )
                if (effectiveState.items.isEmpty()) {
                    Text(
                        text = "No matching foods found for \"${effectiveState.query}\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(
                        state = resultState,
                        modifier = Modifier.height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(effectiveState.items) { product ->
                            val scoreCol = if (product.hasSufficientRatingData) {
                                yukaScoreColor(product.healthScore)
                            } else {
                                MaterialTheme.colorScheme.outline
                            }
                            val kcalLabel = product.measuredKcalPer100g?.let { "${it.toInt()} kcal" } ?: "Unknown kcal"
                            val proteinLabel = product.measuredProteinPer100g?.let { "P ${it.toInt()}g" } ?: "P —"
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onInspectProduct(product, selectedSlot) },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    FoodProductThumbnail(
                                        imageUrl = product.imageUrl,
                                        contentDescription = product.name,
                                        size = 48.dp,
                                        cornerRadius = 11.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = product.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${product.brand.ifBlank { product.healthRating }} • $kcalLabel • $proteinLabel / 100g",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(scoreCol.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (product.hasSufficientRatingData) "${product.healthScore}" else "?",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = scoreCol
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = "Inspect and log ${product.name}",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SavedRecipesSheet(
    pasteModel: NutritionViewModel,
    recipes: List<SavedRecipeEntity>,
    onLogRecipe: (SavedRecipeEntity, MealSlot, Double) -> Unit,
    onEditRecipe: (SavedRecipeEntity) -> Unit,
    onCreateRecipe: (
        name: String,
        ingredients: String,
        servings: Int,
        grams: Double,
        kcal: Double,
        p: Double,
        c: Double,
        f: Double,
        fiber: Double,
        sugar: Double,
        sodium: Double
    ) -> Unit,
    onDeleteRecipe: (Long) -> Unit,
    initialMealSlot: MealSlot = MealSlotSelector.resolveInitialSlot()
) {
    var selectedSlot by rememberSaveable(initialMealSlot) { mutableStateOf(initialMealSlot) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SavedRecipeEntity?>(null) }
    var portionFor by remember { mutableStateOf<SavedRecipeEntity?>(null) }
    var deleting by remember { mutableStateOf<SavedRecipeEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Saved Recipes & Meals", style = MaterialTheme.typography.titleLarge)
            }
            Button(
                onClick = { showCreateDialog = true },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("create_recipe_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New")
            }
        }

        OutlinedButton(pasteModel::openPaste, Modifier.testTag("paste_recipe").fillMaxWidth()) { Text("Paste ingredients") }
        pasteModel.recipeDraft?.let { draft ->
            RecipePaste(pasteModel::dismissPaste, draft, pasteModel::savePaste)
        }
        Text("Log directly into:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MealSlot.entries) { slot ->
                FilterChip(
                    selected = selectedSlot == slot,
                    onClick = { selectedSlot = slot },
                    label = { Text(slot.label) }
                )
            }
        }

        if (recipes.isEmpty()) {
            Text(
                text = "Save your go-to meals (like protein shakes, overnight oats, or meal prep bowls) to log them in one tap.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 18.dp)
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                recipes.forEach { recipe ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(recipe.name, style = MaterialTheme.typography.titleSmall)
                                TextButton(onClick = { editing = recipe; showCreateDialog = true }) { Text("Edit") }
                                if (recipe.ingredientsSummary.isNotBlank()) {
                                    Text(
                                        text = recipe.ingredientsSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${recipe.caloriesPerServing.toInt()} kcal • P ${recipe.proteinPerServingG.toInt()}g • C ${recipe.carbsPerServingG.toInt()}g • F ${recipe.fatPerServingG.toInt()}g",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            FilledTonalButton(
                                onClick = { portionFor = recipe },
                                modifier = Modifier.height(48.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Log")
                            }
                            IconButton(onClick = { deleting = recipe }) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete recipe",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { recipe ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${recipe.name}?") },
            text = { Text("The saved recipe will be removed. Past diary entries stay unchanged.") },
            confirmButton = { TextButton(onClick = {
                if (deleting != null) { deleting = null; onDeleteRecipe(recipe.id) }
            }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
    portionFor?.let { recipe ->
        var raw by rememberSaveable(recipe.id) { mutableStateOf("1") }
        val count = recipePortion(raw)
        ScrollableFormDialog(
            onDismissRequest = { portionFor = null },
            title = { Text("Log ${recipe.name} · ${selectedSlot.label}") },
            text = {
                Column {
                    OutlinedTextField(raw, { raw = it }, singleLine = true, isError = count == null,
                        label = { Text("Servings (0.25–100)") }, modifier = Modifier.testTag("recipe_portion"))
                    if (count != null) {
                        if (recipe.servingGrams > 0) Text("%.1f g".format(recipe.servingGrams * count))
                        Text("%.1f kcal · P %.1f g · C %.1f g · F %.1f g".format(
                            recipe.caloriesPerServing * count, recipe.proteinPerServingG * count,
                            recipe.carbsPerServingG * count, recipe.fatPerServingG * count))
                    }
                }
            },
            confirmButton = { Button(enabled = count != null, onClick = {
                if (count != null && portionFor != null) {
                    portionFor = null
                    onLogRecipe(recipe, selectedSlot, count)
                }
            }) { Text("Log portion") } },
            dismissButton = { TextButton(onClick = { portionFor = null }) { Text("Cancel") } }
        )
    }
    if (showCreateDialog) {
        MultiIngredientRecipeBuilderDialog(
            initial = editing,
            onDismiss = { showCreateDialog = false; editing = null },
            onSave = { name, summary, servings, gramsPerServing, kcal, p, c, f, fiber, sugar, sodium ->
                val original = editing
                if (original == null) onCreateRecipe(name, summary, servings, gramsPerServing, kcal, p, c, f, fiber, sugar, sodium)
                else onEditRecipe(original.copy(name = name.trim(), ingredientsSummary = summary.trim(),
                    servings = servings, servingGrams = gramsPerServing, caloriesPerServing = kcal,
                    proteinPerServingG = p, carbsPerServingG = c, fatPerServingG = f,
                    fiberPerServingG = fiber, sugarPerServingG = sugar, sodiumPerServingMg = sodium))
                editing = null
                showCreateDialog = false
            }
        )
    }
}

internal data class RecipeIngredientItem(
    val id: Int,
    val name: String,
    val grams: Double,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double,
    val fiberPer100g: Double = 0.0
)

internal val COMMON_RECIPE_INGREDIENTS = listOf(
    RecipeIngredientItem(1, "Chicken Breast", 150.0, 165.0, 31.0, 0.0, 3.6, 0.0),
    RecipeIngredientItem(2, "Cooked White Rice", 150.0, 130.0, 2.7, 28.0, 0.3, 0.4),
    RecipeIngredientItem(3, "Rolled Oats", 60.0, 389.0, 16.9, 66.3, 6.9, 10.6),
    RecipeIngredientItem(4, "Whole Egg", 100.0, 155.0, 13.0, 1.1, 11.0, 0.0),
    RecipeIngredientItem(5, "Greek Yogurt 2%", 170.0, 73.0, 10.0, 3.6, 2.0, 0.0),
    RecipeIngredientItem(6, "Whey Protein", 32.0, 380.0, 78.0, 8.0, 5.0, 1.0),
    RecipeIngredientItem(7, "Olive Oil", 14.0, 884.0, 0.0, 0.0, 100.0, 0.0),
    RecipeIngredientItem(8, "Banana", 120.0, 89.0, 1.1, 22.8, 0.3, 2.6),
    RecipeIngredientItem(9, "Peanut Butter", 32.0, 588.0, 25.0, 20.0, 50.0, 6.0),
    RecipeIngredientItem(10, "Broccoli", 100.0, 34.0, 2.8, 7.0, 0.4, 2.6),
    RecipeIngredientItem(11, "Avocado", 100.0, 160.0, 2.0, 8.5, 14.7, 6.7),
    RecipeIngredientItem(12, "Salmon Fillet", 150.0, 208.0, 20.4, 0.0, 13.4, 0.0)
)

@Composable
private fun MultiIngredientRecipeBuilderDialog(
    initial: SavedRecipeEntity?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        ingredients: String,
        servings: Int,
        grams: Double,
        kcal: Double,
        p: Double,
        c: Double,
        f: Double,
        fiber: Double,
        sugar: Double,
        sodium: Double
    ) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name?.toString() ?: "") }
    var servingsText by remember { mutableStateOf(initial?.servings?.toString() ?: "2") }
    var builderMode by remember { mutableStateOf(initial == null) } // true = Multi-ingredient, false = Quick Manual
    var ingredients by remember { mutableStateOf<List<RecipeIngredientItem>>(emptyList()) }
    var nextId by remember { androidx.compose.runtime.mutableIntStateOf(100) }

    // Custom ingredient entry
    var showAddCustom by remember { mutableStateOf(false) }
    var customName by remember { mutableStateOf("") }
    var customGrams by remember { mutableStateOf("100") }
    var customKcal100 by remember { mutableStateOf("") }
    var customP100 by remember { mutableStateOf("") }
    var customC100 by remember { mutableStateOf("") }
    var customF100 by remember { mutableStateOf("") }

    // Manual override mode
    var manualIngredients by remember { mutableStateOf(initial?.ingredientsSummary?.toString() ?: "") }
    var manualGrams by remember { mutableStateOf(initial?.servingGrams?.toString() ?: "300") }
    var manualKcal by remember { mutableStateOf(initial?.caloriesPerServing?.toString() ?: "") }
    var manualP by remember { mutableStateOf(initial?.proteinPerServingG?.toString() ?: "") }
    var manualC by remember { mutableStateOf(initial?.carbsPerServingG?.toString() ?: "") }
    var manualF by remember { mutableStateOf(initial?.fatPerServingG?.toString() ?: "") }
    var manualFiber by remember { mutableStateOf(initial?.fiberPerServingG?.toString() ?: "") }

    val servingsCount = (servingsText.toIntOrNull() ?: 1).coerceIn(1, 24)
    val totalGrams = ingredients.sumOf { it.grams }
    val totalKcal = ingredients.sumOf { it.kcalPer100g * it.grams / 100.0 }
    val totalP = ingredients.sumOf { it.proteinPer100g * it.grams / 100.0 }
    val totalC = ingredients.sumOf { it.carbsPer100g * it.grams / 100.0 }
    val totalF = ingredients.sumOf { it.fatPer100g * it.grams / 100.0 }
    val totalFiber = ingredients.sumOf { it.fiberPer100g * it.grams / 100.0 }

    val perServingGrams = if (totalGrams > 0) totalGrams / servingsCount else 250.0
    val perServingKcal = totalKcal / servingsCount
    val perServingP = totalP / servingsCount
    val perServingC = totalC / servingsCount
    val perServingF = totalF / servingsCount
    val perServingFiber = totalFiber / servingsCount

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Recipe Builder", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Add ingredients to auto-calculate macros per serving",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = builderMode,
                            onClick = { builderMode = true },
                            label = { Text("Ingredient Math") }
                        )
                        FilterChip(
                            selected = !builderMode,
                            onClick = { builderMode = false },
                            label = { Text("Manual Macros") }
                        )
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Recipe Name") },
                            placeholder = { Text("e.g. Chicken Rice Bowl") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1.8f)
                                .testTag("recipe_name_input")
                        )
                        OutlinedTextField(
                            value = servingsText,
                            onValueChange = { servingsText = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Servings") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("recipe_servings_input")
                        )
                    }
                }

                if (builderMode) {
                    item {
                        Text(
                            text = "Quick-Add Common Ingredients",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(COMMON_RECIPE_INGREDIENTS, key = { it.id }) { preset ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val id = nextId++
                                        ingredients = ingredients + preset.copy(id = id)
                                    },
                                    label = { Text("+ ${preset.name} (${preset.grams.toInt()}g)") }
                                )
                            }
                        }
                    }

                    item {
                        OutlinedButton(
                            onClick = { showAddCustom = !showAddCustom },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (showAddCustom) "Hide Custom Ingredient Form" else "Add Custom Ingredient")
                        }
                    }

                    if (showAddCustom) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = customName,
                                            onValueChange = { customName = it },
                                            label = { Text("Ingredient") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1.6f)
                                        )
                                        OutlinedTextField(
                                            value = customGrams,
                                            onValueChange = { customGrams = it },
                                            label = { Text("Grams") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = customKcal100,
                                            onValueChange = { customKcal100 = it },
                                            label = { Text("kcal/100g") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = customP100,
                                            onValueChange = { customP100 = it },
                                            label = { Text("P/100g") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedTextField(
                                            value = customC100,
                                            onValueChange = { customC100 = it },
                                            label = { Text("C/100g") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = customF100,
                                            onValueChange = { customF100 = it },
                                            label = { Text("F/100g") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            if (customName.isNotBlank()) {
                                                val p = customP100.replace(",", ".").toDoubleOrNull() ?: 0.0
                                                val c = customC100.replace(",", ".").toDoubleOrNull() ?: 0.0
                                                val f = customF100.replace(",", ".").toDoubleOrNull() ?: 0.0
                                                val k = customKcal100.replace(",", ".").toDoubleOrNull() ?: (p * 4 + c * 4 + f * 9)
                                                val g = (customGrams.replace(",", ".").toDoubleOrNull() ?: 100.0).coerceAtLeast(1.0)
                                                ingredients = ingredients + RecipeIngredientItem(
                                                    id = nextId++,
                                                    name = customName.trim(),
                                                    grams = g,
                                                    kcalPer100g = k,
                                                    proteinPer100g = p,
                                                    carbsPer100g = c,
                                                    fatPer100g = f
                                                )
                                                customName = ""
                                                customGrams = "100"
                                                customKcal100 = ""
                                                customP100 = ""
                                                customC100 = ""
                                                customF100 = ""
                                                showAddCustom = false
                                            }
                                        },
                                        enabled = customName.isNotBlank(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                    ) {
                                        Text("Add to Recipe")
                                    }
                                }
                            }
                        }
                    }

                    if (ingredients.isNotEmpty()) {
                        item {
                            Text(
                                text = "Ingredients (${ingredients.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        items(ingredients, key = { it.id }) { ing ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ing.name, style = MaterialTheme.typography.labelLarge)
                                        Text(
                                            text = "${ing.grams.toInt()}g • ${(ing.kcalPer100g * ing.grams / 100.0).toInt()} kcal • P ${(ing.proteinPer100g * ing.grams / 100.0).toInt()}g",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            ingredients = ingredients.map {
                                                if (it.id == ing.id) it.copy(grams = (it.grams - 25.0).coerceAtLeast(10.0)) else it
                                            }
                                        }
                                    ) { Text("-25g") }
                                    TextButton(
                                        onClick = {
                                            ingredients = ingredients.map {
                                                if (it.id == ing.id) it.copy(grams = it.grams + 25.0) else it
                                            }
                                        }
                                    ) { Text("+25g") }
                                    IconButton(
                                        onClick = { ingredients = ingredients.filterNot { it.id == ing.id } }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Remove ${ing.name}",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Per Serving (1 of $servingsCount • ${perServingGrams.toInt()} g)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${perServingKcal.toInt()} kcal • P ${perServingP.toInt()}g • C ${perServingC.toInt()}g • F ${perServingF.toInt()}g • Fiber ${perServingFiber.toInt()}g",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = "Batch total: ${totalKcal.toInt()} kcal (${totalGrams.toInt()} g)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = manualIngredients,
                                onValueChange = { manualIngredients = it },
                                label = { Text("Ingredients summary") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = manualGrams,
                                    onValueChange = { manualGrams = it },
                                    label = { Text("Serving (g)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = manualKcal,
                                    onValueChange = { manualKcal = it },
                                    label = { Text("kcal / srv") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = manualP,
                                    onValueChange = { manualP = it },
                                    label = { Text("P (g)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = manualC,
                                    onValueChange = { manualC = it },
                                    label = { Text("C (g)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = manualF,
                                    onValueChange = { manualF = it },
                                    label = { Text("F (g)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = manualFiber,
                                onValueChange = { manualFiber = it },
                                label = { Text("Fiber (g, optional)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            val canSave = name.isNotBlank() && servingsText.toIntOrNull() in 1..24 &&
                (if (builderMode) ingredients.isNotEmpty() else manualKcal.isNotBlank() &&
                    manualGrams.isNotBlank() && listOf(manualGrams, manualKcal, manualP, manualC, manualF, manualFiber)
                        .all { value -> value.isBlank() || value.replace(",", ".").toDoubleOrNull()?.let { it.isFinite() && it >= 0 } == true })
            Button(
                onClick = {
                    if (builderMode) {
                        val summary = ingredients.joinToString(", ") { "${it.name} ${it.grams.toInt()}g" }
                        onSave(
                            name,
                            summary,
                            servingsCount,
                            perServingGrams,
                            perServingKcal,
                            perServingP,
                            perServingC,
                            perServingF,
                            perServingFiber,
                            initial?.sugarPerServingG ?: 0.0,
                            initial?.sodiumPerServingMg ?: 0.0
                        )
                    } else {
                        val p = manualP.replace(",", ".").toDoubleOrNull() ?: 0.0
                        val c = manualC.replace(",", ".").toDoubleOrNull() ?: 0.0
                        val f = manualF.replace(",", ".").toDoubleOrNull() ?: 0.0
                        val k = manualKcal.replace(",", ".").toDoubleOrNull() ?: (p * 4 + c * 4 + f * 9)
                        onSave(
                            name,
                            manualIngredients,
                            servingsCount,
                            manualGrams.replace(",", ".").toDoubleOrNull() ?: 250.0,
                            k,
                            p,
                            c,
                            f,
                            manualFiber.replace(",", ".").toDoubleOrNull() ?: 0.0,
                            initial?.sugarPerServingG ?: 0.0,
                            initial?.sodiumPerServingMg ?: 0.0
                        )
                    }
                },
                enabled = canSave,
                modifier = Modifier.testTag("save_recipe_confirm_btn")
            ) {
                Text("Save Recipe")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun QuickAddCaloriesDialog(
    onDismiss: () -> Unit,
    onQuickAdd: (MealSlot, Double, Double, Double, Double) -> Unit,
    initialMealSlot: MealSlot = MealSlotSelector.resolveInitialSlot(),
    dateKey: String? = null,
    onEvidence: (String) -> Unit = {},
) {
    var slot by androidx.compose.runtime.saveable.rememberSaveable(initialMealSlot) { mutableStateOf(initialMealSlot) }
    var kcal by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var protein by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var carbs by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var fat by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick Add Calories & Macros" + (dateKey?.let { " · $it" } ?: "")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MealSlot.entries) { s ->
                        FilterChip(selected = slot == s, onClick = { slot = s }, label = { Text(s.label) })
                    }
                }
                OutlinedTextField(
                    value = kcal,
                    onValueChange = { kcal = it },
                    label = { Text("Calories (kcal)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Leave unknown values blank. Enter totals per portion.", style = MaterialTheme.typography.bodySmall)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = protein,
                        onValueChange = { protein = it },
                        label = { Text("Protein (g)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = carbs,
                        onValueChange = { carbs = it },
                        label = { Text("Carbohydrates (g)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fat,
                        onValueChange = { fat = it },
                        label = { Text("Fat (g)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (listOf(protein, carbs, fat).all { raw ->
                        raw.replace(',', '.').toDoubleOrNull()?.let { it in 0.0..5000.0 } == true
                    }) {
                    TextButton({
                        fun grams(raw: String) = raw.replace(',', '.').toDouble()
                        kcal = (4 * grams(protein) + 4 * grams(carbs) + 9 * grams(fat)).prettyAmount()
                    }) { Text("Estimate calories from these macros") }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = protein.replace(",", ".").toDoubleOrNull() ?: 0.0
                    val c = carbs.replace(",", ".").toDoubleOrNull() ?: 0.0
                    val f = fat.replace(",", ".").toDoubleOrNull() ?: 0.0
                    val k = kcal.replace(",", ".").toDoubleOrNull() ?: 0.0
                    onEvidence(app.rynpace.github.data.local.editedFields(missingManualFields("", "", ""), kcal, protein, carbs, fat))
                    onQuickAdd(slot, k, p, c, f)
                },
                enabled = listOf(kcal, protein, carbs, fat).any { it.isNotBlank() } &&
                    (kcal.isBlank() || kcal.replace(',', '.').toDoubleOrNull()?.let { it in 0.0..50_000.0 } == true) &&
                    listOf(protein, carbs, fat).all { raw ->
                        raw.isBlank() || raw.replace(',', '.').toDoubleOrNull()?.let { it in 0.0..5000.0 } == true
                    }
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
