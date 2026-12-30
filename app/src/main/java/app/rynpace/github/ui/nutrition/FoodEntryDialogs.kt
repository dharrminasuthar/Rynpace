package app.rynpace.github.ui.nutrition
import app.rynpace.github.data.local.MacroField
import app.rynpace.github.data.local.editedFields
import app.rynpace.github.data.local.incompleteNutrition

import app.rynpace.github.ui.labelRes
import app.rynpace.github.R
import androidx.compose.ui.res.stringResource
import java.util.Locale
import androidx.compose.foundation.layout.FlowRow
import app.rynpace.github.ui.ScrollableFormDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.isCalorieOnly
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun AddManualFoodDialog(
    slot: MealSlot,
    onDismiss: () -> Unit,
    dateKey: String? = null,
    initialName: String = "",
    onEvidence: (String) -> Unit = {},
    onSave: (
        name: String,
        grams: Double,
        kcal: Double,
        p: Double,
        c: Double,
        f: Double,
        fiber: Double,
        sugar: Double,
        sodiumMg: Double
    ) -> Unit
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var grams by rememberSaveable { mutableStateOf("") }
    var details by rememberSaveable { mutableStateOf(false) }
    var kcal by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var protein by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var carbs by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var fat by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var fiber by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var sugar by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var sodium by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val bringIntoViewScope = rememberCoroutineScope()
    val sodiumBringIntoView = remember { BringIntoViewRequester() }

    ScrollableFormDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.feature_add_to_meal, stringResource(slot.labelRes()))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                dateKey?.let { Text(it) }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.ui_food_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().testTag("manual_food_name_input")
                )
            Text(stringResource(R.string.ux_energy_entry), style = MaterialTheme.typography.bodySmall)
                FlowRow(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = grams,
                        onValueChange = { grams = it },
                    label = { Text(stringResource(R.string.ux_no_weight)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.widthIn(max = 248.dp).fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = kcal,
                        onValueChange = { kcal = it },
                    label = { Text(stringResource(R.string.ux_optional_energy)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.widthIn(max = 248.dp).fillMaxWidth()
                    )
                }
            TextButton({ details = !details }, Modifier.testTag("manual_food_details")) {
                Text(stringResource(R.string.ux_nutrients))
            }
            if (details) {
                FlowRow(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = protein,
                        onValueChange = { protein = it },
                        label = { Text(stringResource(R.string.ui_protein_g)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.widthIn(max = 248.dp).fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = carbs,
                        onValueChange = { carbs = it },
                        label = { Text(stringResource(R.string.ui_carbs_g)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.widthIn(max = 248.dp).fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fat,
                        onValueChange = { fat = it },
                        label = { Text(stringResource(R.string.ui_fat_g)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.widthIn(max = 248.dp).fillMaxWidth()
                    )
                }
                FlowRow(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = fiber,
                        onValueChange = { fiber = it },
                        label = { Text(stringResource(R.string.ui_fiber_g)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.widthIn(max = 248.dp).fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sugar,
                        onValueChange = { sugar = it },
                        label = { Text(stringResource(R.string.ui_sugar_g)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.widthIn(max = 248.dp).fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sodium,
                        onValueChange = { sodium = it },
                        label = { Text(stringResource(R.string.ux_sodium)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done
                        ),
                        modifier = Modifier
                            .widthIn(max = 248.dp)
                            .fillMaxWidth()
                            .bringIntoViewRequester(sodiumBringIntoView)
                            .onFocusEvent { focusState ->
                                if (focusState.isFocused) {
                                    bringIntoViewScope.launch { sodiumBringIntoView.bringIntoView() }
                                }
                            }
                            .testTag("manual_food_sodium_input")
                    )
            }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val p = protein.replace(",", ".").toDoubleOrNull() ?: 0.0
                    val c = carbs.replace(",", ".").toDoubleOrNull() ?: 0.0
                    val f = fat.replace(",", ".").toDoubleOrNull() ?: 0.0
                val computedKcal = kcal.replace(",", ".").toDoubleOrNull() ?: 0.0
                onEvidence(editedFields(missingManualFields(fiber, sugar, sodium), kcal, protein, carbs, fat))
                    onSave(
                        name,
                    grams.replace(",", ".").toDoubleOrNull() ?: 0.0,
                        computedKcal,
                        p,
                        c,
                        f,
                        fiber.replace(",", ".").toDoubleOrNull() ?: 0.0,
                        sugar.replace(",", ".").toDoubleOrNull() ?: 0.0,
                        sodium.replace(",", ".").toDoubleOrNull() ?: 0.0
                    )
                },
                modifier = Modifier.testTag("manual_food_save_btn"),
            enabled = name.isNotBlank() &&
                (grams.isBlank() || (grams.replace(",", ".").toDoubleOrNull() ?: 0.0) in 0.01..10000.0) &&
                    listOf(kcal, protein, carbs, fat, fiber, sugar, sodium).all { text ->
                        text.isBlank() || text.replace(",", ".").toDoubleOrNull()?.let { it in 0.0..100000.0 } == true
                    }
            ) {
            Text(stringResource(if (kcal.isBlank()) R.string.ux_note else R.string.ux_log_total))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
        }
    )
}

@Composable
internal fun EditFoodServingDialog(
    food: FoodLogEntity,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit,
    onEvidence: (String) -> Unit = {},
    onConfirmDirectTotals: ((kcal: Double, proteinG: Double, carbsG: Double, fatG: Double, assignedGrams: Double?) -> Unit)? = null
) {
    if ((food.isCalorieOnly || food.incompleteNutrition) && onConfirmDirectTotals != null) {
        fun value(field: String, amount: Double) =
            if (field in food.missingFields.orEmpty().split(',')) "" else amount.prettyAmount()
        var kcalText by rememberSaveable(food.id) { mutableStateOf(value(MacroField.CALORIES, food.calories)) }
        var proteinText by rememberSaveable(food.id) { mutableStateOf(value(MacroField.PROTEIN, food.proteinG)) }
        var carbsText by rememberSaveable(food.id) { mutableStateOf(value(MacroField.CARBS, food.carbsG)) }
        var fatText by rememberSaveable(food.id) { mutableStateOf(value(MacroField.FAT, food.fatG)) }
        var assignGramsText by rememberSaveable(food.id) {
            mutableStateOf(if (food.isCalorieOnly) "" else food.servingGrams.prettyAmount())
        }

        val parsedKcal = kcalText.replace(",", ".").toDoubleOrNull()?.coerceIn(0.0, 50_000.0)
        val parsedPro = proteinText.replace(",", ".").toDoubleOrNull()?.coerceIn(0.0, 5_000.0) ?: 0.0
        val parsedCarbs = carbsText.replace(",", ".").toDoubleOrNull()?.coerceIn(0.0, 5_000.0) ?: 0.0
        val parsedFat = fatText.replace(",", ".").toDoubleOrNull()?.coerceIn(0.0, 5_000.0) ?: 0.0
        val parsedAssignedGrams = assignGramsText.trim()
            .takeIf { it.isNotEmpty() }
            ?.replace(",", ".")
            ?.toDoubleOrNull()
        val weightInputError = assignGramsText.trim().isNotEmpty() &&
            (parsedAssignedGrams == null || parsedAssignedGrams < 1.0 || parsedAssignedGrams > 5000.0)

        AlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Column {
                    Text(stringResource(R.string.ux_use_measured), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = food.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                    text = stringResource(R.string.ux_energy_entry),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = kcalText,
                        onValueChange = { kcalText = it },
                        label = { Text(stringResource(R.string.ui_calories_kcal)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_quick_add_kcal_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = proteinText,
                            onValueChange = { proteinText = it },
                            label = { Text(stringResource(R.string.ui_protein_g)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_quick_add_protein_input"),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = carbsText,
                            onValueChange = { carbsText = it },
                            label = { Text(stringResource(R.string.ui_carbs_g)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_quick_add_carbs_input"),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = fatText,
                            onValueChange = { fatText = it },
                            label = { Text(stringResource(R.string.ui_fat_g)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_quick_add_fat_input"),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    OutlinedTextField(
                        value = assignGramsText,
                        onValueChange = { assignGramsText = it },
                        label = { Text(stringResource(R.string.ui_assign_measured_weight_g_optional)) },
                        placeholder = { Text(stringResource(R.string.ui_leave_blank_to_keep_calorie_only)) },
                        singleLine = true,
                        isError = weightInputError,
                        supportingText = if (weightInputError) {
                            { Text(stringResource(R.string.ui_enter_a_valid_weight_between_1_and_5000_g)) }
                        } else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_quick_add_assign_grams_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
            Button(
                enabled = (kcalText.isBlank() || kcalText.replace(',', '.').toDoubleOrNull()?.let { it in 0.0..50000.0 } == true) &&
                    !weightInputError && listOf(proteinText, carbsText, fatText).all { raw ->
                        raw.isBlank() || raw.replace(',', '.').toDoubleOrNull()?.let { it in 0.0..5000.0 } == true
                    },
                onClick = {
                    if (!weightInputError) {
                        onEvidence(editedFields(food.missingFields, kcalText, proteinText, carbsText, fatText))
                        onConfirmDirectTotals(parsedKcal ?: 0.0, parsedPro, parsedCarbs, parsedFat, parsedAssignedGrams)
                        }
                    },
                    modifier = Modifier.testTag("confirm_edit_serving_btn")
                ) {
                    Text(stringResource(R.string.ui_update))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
            }
        )
        return
    }

    var gramsText by rememberSaveable(food.id) { mutableStateOf(food.servingGrams.prettyAmount()) }
    val baseGrams = food.servingGrams.coerceAtLeast(0.01)
    val grams = gramsText.replace(",", ".").toDoubleOrNull()?.takeIf { it in 0.01..5000.0 }
    val parsedGrams = grams ?: baseGrams
    val ratio = parsedGrams / baseGrams

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.ui_edit_serving_size), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = food.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = gramsText,
                    onValueChange = { gramsText = it },
                    label = { Text(stringResource(R.string.ui_serving_weight_g)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_serving_grams_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(0.5 to "0.5×", 0.75 to "0.75×", 1.5 to "1.5×", 2.0 to "2×")) { (mult, label) ->
                        val targetG = (baseGrams * mult).coerceIn(0.01, 5000.0)
                        FilterChip(
                            selected = parsedGrams == targetG,
                            onClick = { gramsText = targetG.prettyAmount() },
                            label = { Text(stringResource(R.string.feature_macro_target, label, targetG.prettyAmount())) }
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.ui_updated_nutrition_preview),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(
                                R.string.tracking_serving_preview,
                                stringResource(R.string.tracking_whole_number, (food.calories * ratio).toInt()),
                                food.proteinG * ratio,
                                food.carbsG * ratio,
                                food.fatG * ratio
                            ),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(parsedGrams) }, enabled = grams != null,
                modifier = Modifier.testTag("confirm_edit_serving_btn")
            ) {
                Text(stringResource(R.string.ui_update))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
        }
    )
}
