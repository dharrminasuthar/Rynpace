package app.rynpace.github.ui.nutrition

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.local.SavedRecipeEntity
import java.math.BigDecimal

internal data class IngredientLine(val original: String, val name: String, val amount: Double?, val unit: String) {
    val valid get() = amount != null && amount in 0.001..100000.0 && unit.isNotBlank() &&
        name.isNotBlank() && name.any { it.isLetter() } && name.none { it in ",;\n" }
    val text get() = if (valid) "${BigDecimal.valueOf(amount!!).stripTrailingZeros().toPlainString()} $unit $name" else original
    val grams get() = when(unit) { "kg" -> amount?.times(1000); "g" -> amount; else -> null }
}

private val units = mapOf("grams" to "g", "gram" to "g", "cups" to "cup", "pcs" to "pc",
    "pieces" to "pc", "piece" to "pc", "tablespoons" to "tbsp", "tablespoon" to "tbsp",
    "teaspoons" to "tsp", "teaspoon" to "tsp", "litres" to "l", "liters" to "l")
private const val quantity = """(?:\d+\s+)?\d+/\d+|\d*\.\d+|\d+"""
private const val unitNames = """kg|g|grams?|ml|l|litres|liters|oz|cups?|tbsp|tablespoons?|tsp|teaspoons?|pcs?|pieces?"""
private val prefix = Regex("^($quantity)\\s*($unitNames)\\s+(.+)$",RegexOption.IGNORE_CASE)
private val suffix = Regex("^(.+?)\\s+($quantity)\\s*($unitNames)$",RegexOption.IGNORE_CASE)

internal fun parseIngredient(raw: String): IngredientLine {
    val line = raw.trim().removePrefix("- ").removePrefix("• ")
        .replace("½", " 1/2").replace("¼"," 1/4").replace("¾"," 3/4")
        .replace("⅓"," 1/3").replace("⅔"," 2/3").trim().replace(Regex("\\s+")," ")
    val start = prefix.matchEntire(line)?.groupValues
    val end = suffix.matchEntire(line)?.groupValues
    if (start == null && end == null) return IngredientLine(raw, line, null, "")
    val value = start?.get(1) ?: end!![2]
    val unit = (start?.get(2) ?: end!![3]).lowercase()
    val name = start?.get(3) ?: end!![1]
    val parsed = if ('/' in value) {
        val whole = value.substringBefore(' ', "0").toDoubleOrNull() ?: 0.0
        whole + value.substringAfterLast(' ').substringBefore('/').toDouble() / value.substringAfter('/').toDouble()
    } else value.toDoubleOrNull()
    return IngredientLine(raw, name.trim(), parsed?.takeIf { it.isFinite() }, units[unit] ?: unit)
}

internal fun importedRecipe(title: String, count: Int, lines: List<IngredientLine>, values: List<String>): SavedRecipeEntity? {
    if (title.isBlank() || count !in 1..24 || lines.isEmpty() || lines.any { !it.valid } || values.size != 8) return null
    val perServing = values.map { raw ->
        (raw.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..1000000.0 } ?: return null) / count
    }
    if (perServing[0] < 10) return null
    return SavedRecipeEntity(name = title.trim(), ingredientsSummary = lines.joinToString("\n") { it.text },
        servings = count, servingGrams = perServing[0], caloriesPerServing = perServing[1],
        proteinPerServingG = perServing[2], carbsPerServingG = perServing[3], fatPerServingG = perServing[4],
        fiberPerServingG = perServing[5], sugarPerServingG = perServing[6], sodiumPerServingMg = perServing[7])
}

internal class RecipeDraft {
    var pasted by mutableStateOf("")
    var original by mutableStateOf<List<String>>(emptyList())
    var edits by mutableStateOf<List<String?>>(emptyList())
    var name by mutableStateOf("")
    var portions by mutableStateOf("1")
    var totals by mutableStateOf(List(8) { "" })
    var saving by mutableStateOf(false)
    var saveFailed by mutableStateOf(false)

    fun editLine(index: Int, value: String?) {
        if (edits[index] == value) return
        edits = edits.toMutableList().apply { set(index, value) }
        totals = List(8) { "" }
    }
}

@Composable
internal fun RecipePaste(
    dismiss: () -> Unit,
    draft: RecipeDraft = remember { RecipeDraft() },
    save: (SavedRecipeEntity) -> Unit
) = with(draft) {
    if (original.isEmpty()) {
        val rows = pasted.lines().filter(String::isNotBlank)
        FuelDialog("Paste a recipe", "Review lines", rows.size in 1..60, dismiss, {
            original = rows
            edits = rows.map { parseIngredient(it).text }
        }) {
            Text("One ingredient per line, up to 60. Paste here yourself. This stays on the device.")
            OutlinedTextField(pasted, { pasted = it.take(10000) }, label = { Text("Ingredients") },
                placeholder = { Text("100 g Rolled Oats\n1/2 cup milk") }, minLines = 4,
                modifier = Modifier.fillMaxWidth().testTag("paste_ingredients"))
        }
        return@with
    }
    val rows = remember(edits) { edits.filterNotNull().map(::parseIngredient) }
    val matches = rows.map { row -> COMMON_RECIPE_INGREDIENTS.singleOrNull { it.name.equals(row.name,true) } }
    val canEstimate = rows.isNotEmpty() && rows.all { it.valid && it.grams != null } && matches.none { it == null }
    val fields = listOf("Batch weight (g)", "Calories (kcal)", "Protein (g)", "Carbs (g)", "Fat (g)",
        "Fiber (g)", "Sugar (g)", "Sodium (mg)")
    val recipe = importedRecipe(name, portions.toIntOrNull() ?: 0, rows, totals)
    FuelDialog("Review ingredients", "Save recipe", recipe != null && !saving, dismiss, { recipe?.let(save) }) {
        if (saveFailed) Text("Could not save. Your edits are still here. Try again.")
        OutlinedTextField(name, { name = it.take(256) }, label = { Text("Recipe name") }, singleLine = true)
        OutlinedTextField(portions, { portions = it.take(3) }, label = { Text("Servings (1–24)") }, singleLine = true)
        Text("Check amounts, allergens and names. Correct each line or remove it. Changes reset the batch totals.")
        original.forEachIndexed { index, source ->
            val value = edits[index]
            Text("Original · $source", style = MaterialTheme.typography.labelMedium)
            if (value != null) {
                val row = parseIngredient(value)
                OutlinedTextField(value, { next -> editLine(index, next.take(10000)) },
                    label = { Text("Quantity, unit and name") }, singleLine = true, isError = !row.valid)
                Text(when {
                    !row.valid -> "Enter a measured amount, e.g. 2 pc apples."
                    row.grams == null -> "Volume or count · supply measured totals below."
                    COMMON_RECIPE_INGREDIENTS.none { it.name.equals(row.name,true) } -> "No exact local match · supply measured totals."
                    else -> "Local food match · ${row.name}"
                })
            }
            TextButton({ editLine(index, if (value == null) source else null) }) {
                Text(if (value == null) "Restore line" else "Remove line")
            }
        }
        Text("Whole batch", style = MaterialTheme.typography.titleMedium)
        Text("Use verified nutrition totals. Enter 0 only for a known zero. Weight must be at least 10 g per serving.")
        if (canEstimate) OutlinedButton({
            val ingredients = rows.zip(matches) { row, match -> requireNotNull(match).copy(grams = requireNotNull(row.grams)) }
            val estimates = listOf(ingredients.sumOf { it.grams },
                ingredients.sumOf { it.grams * it.kcalPer100g / 100 },
                ingredients.sumOf { it.grams * it.proteinPer100g / 100 },
                ingredients.sumOf { it.grams * it.carbsPer100g / 100 },
                ingredients.sumOf { it.grams * it.fatPer100g / 100 },
                ingredients.sumOf { it.grams * it.fiberPer100g / 100 })
            totals = estimates.map { it.prettyAmount() } + totals.takeLast(2)
        }) { Text("Use estimates from exact local matches") }
        fields.forEachIndexed { index, label ->
            OutlinedTextField(totals[index], { next -> totals = totals.toMutableList().apply { set(index,next.take(32)) } },
                label = { Text(label) }, singleLine = true)
        }
        if (recipe != null) Text("Per serving · ${recipe.caloriesPerServing.prettyAmount()} kcal · ${recipe.servingGrams.prettyAmount()} g")
    }
}
