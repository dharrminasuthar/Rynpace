@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.rynpace.github.ui.nutrition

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

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

internal fun Double.prettyAmount() = toString().removeSuffix(".0")

@Composable
internal fun FuelTabs(current: Int, onTab: (Int) -> Unit) {
    val tabs = listOf(0 to R.string.tracking_diary, 3 to R.string.fu_plan,
        2 to R.string.tracking_recipes, 4 to R.string.ux_shop, 1 to R.string.ux_fast)
    Box(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
        app.rynpace.github.ui.components.JourneyTabs(tabs.map { stringResource(it.second) }, current, "fuel_tab",
            tabs.map { it.first }, onSelect = onTab)
    }
}

@Composable
internal fun FuelField(title: String, value: String, number: Boolean = false, update: (String) -> Unit) {
    OutlinedTextField(value, update, label = { Text(title) }, modifier = Modifier.fillMaxWidth(),
        singleLine = number, keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text))
}

@Composable
internal fun <T> FuelChoices(items: List<T>, selected: T?, label: (T) -> String, choose: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            FilterChip(item == selected, { choose(item) }, label = { Text(label(item)) })
        }
    }
}

@Composable
internal fun FuelDialog(title: String, action: String, valid: Boolean, dismiss: () -> Unit, save: () -> Unit,
    fields: @Composable ColumnScope.() -> Unit) {
    app.rynpace.github.ui.ScrollableFormDialog(onDismissRequest = dismiss, title = { Text(title) },
        text = { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = fields) },
        confirmButton = { Button(onClick = save, enabled = valid) { Text(action) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.ui_cancel)) } })
}

@Composable
internal fun OrganizeFood(row: FoodLogEntity, all: List<FoodLogEntity>, favorites: List<FavoriteFoodEntity>,
    vm: NutritionViewModel, dismiss: () -> Unit) {
    // Freeze the source until confirmation. The transaction will reject a concurrent edit.
    val meal = remember(row.id) { all.filter { it.mealSlot == row.mealSlot } }
    var dayKey by rememberSaveable { mutableStateOf(row.dateKey) }
    var slot by rememberSaveable { mutableStateOf(MealSlot.fromKey(row.mealSlot)) }
    var percent by rememberSaveable { mutableStateOf("100") }
    var whole by rememberSaveable { mutableStateOf(false) }
    var replacementId by rememberSaveable { mutableStateOf<Long?>(null) }
    val replacement = favorites.find { it.id == replacementId }
    val portion = percent.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.01..100.0 }?.div(100)
    val day = runCatching { LocalDate.parse(dayKey) }.getOrElse { LocalDate.now() }
    val source = if (whole) meal else listOf(meal.first { it.id == row.id })
    val target by remember(dayKey) { vm.destination(dayKey) }.collectAsStateWithLifecycle(initialValue = null)
    val preview = if (portion == null || (replacementId != null && replacement == null)) emptyList()
        else source.flatMap { it.distribute(day, slot, portion, replacement) }
    val moved = preview.filter { portion == 1.0 || it.id == 0L }
    val overlap = target.orEmpty().count { item ->
        item.mealSlot == slot.key && source.none { it.id == item.id } &&
            moved.any { it.name.equals(item.name, true) && it.barcode == item.barcode }
    }
    FuelDialog(row.name, "Apply changes", target != null && preview.isNotEmpty() && preview != source,
        dismiss, { vm.commitFoodEdit(source, preview, whole); dismiss() }) {
        Text(listOfNotNull(row.labelSource, row.barcode, row.dateKey).joinToString(" · "))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { dayKey = day.minusDays(1).toString() }) { Text("−1 d") }
            Text(dayKey, Modifier.weight(1f))
            TextButton(onClick = { dayKey = day.plusDays(1).toString() }) { Text("+1 d") }
        }
        FuelChoices(MealSlot.entries, slot, { it.label }) { slot = it }
        if (meal.size > 1 && replacement == null) {
            FilterChip(whole, { whole = !whole }, label = { Text("Whole meal · ${meal.size} entries") })
        }
        if (replacement == null) FuelField("Move % · leave the rest here", percent, true) { percent = it }
        if (!whole && favorites.isNotEmpty()) {
            Text("Replace with a favorite serving")
            FuelChoices(favorites, replacement, { it.name }) {
                replacementId = if (it == replacement) null else it.id
                percent = "100"
            }
        }
        if (preview.isNotEmpty()) {
            val energy = moved.completeEnergy()?.let { "${it.toInt()} kcal" } ?: stringResource(R.string.ux_missing)
            Text("To ${slot.label} · $dayKey · $energy")
        }
        if (overlap > 0) Text("Already here · $overlap similar entries. Applying will keep both.",
            color = MaterialTheme.colorScheme.error)
    }
}
