package app.rynpace.github

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

private data class Shortcut(val key: String, val label: Int, val icon: ImageVector, val run: () -> Unit)

internal fun pinnedShortcuts(csv: String, keys: List<String>): List<String> =
    csv.split(',').filter { it in keys }.distinct().take(2)

@Composable
internal fun QuickLogSheetContent(
    quickWaterLabel: String,
    onLogWater: () -> Unit,
    onStartWorkout: () -> Unit,
    onOpenFood: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenAiMeal: () -> Unit,
    onOpenAiCoach: () -> Unit,
    pins: String = "water,workout",
    active: Boolean = false,
    onSavePins: (String) -> Unit = {},
    waterChoices: Map<Int, String> = emptyMap(),
    waterUnit: app.rynpace.github.data.preferences.WaterUnit = app.rynpace.github.data.preferences.WaterUnit.ML,
    onScanFood: (() -> Unit)? = null,
    onChooseWater: (Int) -> Unit = {},
    onDescribeMeal: (() -> Unit)? = null,
    onRepeatYesterday: (() -> Unit)? = null,
    dueSupplements: List<Pair<String, () -> Unit>> = emptyList(),
    eatAgainItems: List<Pair<String, () -> Unit>> = emptyList()
) {
    val actions = listOf(
        Shortcut("water", R.string.rp_water, Icons.Default.WaterDrop, onLogWater),
        Shortcut("workout", if (active) R.string.rp_resume else R.string.ux_start_empty, Icons.Default.FitnessCenter, onStartWorkout),
        Shortcut("food", R.string.ux_meal_add, Icons.Default.Restaurant, onOpenFood),
        Shortcut("stats", R.string.rp_stats, Icons.Default.MonitorWeight, onOpenStats),
        Shortcut("ai_meal", R.string.rp_photo, Icons.Default.CameraAlt, onOpenAiMeal),
        Shortcut("ai_coach", R.string.rp_ai, Icons.Default.AutoAwesome, onOpenAiCoach)
    ) + listOfNotNull(onScanFood?.let { Shortcut("scan", R.string.ux_quick_scan, Icons.Default.QrCodeScanner, it) })
    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf(pins) }
    val pinned = pinnedShortcuts(if (editing) draft else pins, actions.map { it.key })
    val ordered = if (editing) actions else actions.sortedBy { pinned.indexOf(it.key).let { i -> if (i < 0) actions.size else i } }
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
            .testTag("quick_log_sheet_scroll_container").padding(horizontal = 20.dp).padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(stringResource(if (editing) R.string.rp_custom else R.string.rp_quick),
            style = MaterialTheme.typography.headlineSmall)
        if (editing) {
            Text(stringResource(R.string.rp_edit_pins), color = colors.onSurfaceVariant)
        } else if (onDescribeMeal != null || onRepeatYesterday != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                onDescribeMeal?.let { action ->
                    FilledTonalButton(
                        onClick = action,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("quick_log_describe_meal_btn"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.EditNote, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.quick_describe_meal), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
                onRepeatYesterday?.let { action ->
                    OutlinedButton(
                        onClick = action,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("quick_log_repeat_yesterday_btn"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.quick_repeat_yesterday), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
        ordered.forEach { item ->
            key(item.key) {
                if (item.key == "water" && !editing && waterChoices.isNotEmpty()) {
                    WaterChoices(waterChoices, waterUnit, onChooseWater)
                } else if (editing || item.key in pinned || item.key !in setOf("ai_meal", "ai_coach")) {
                    val selected = item.key in pinned
                    val label = stringResource(item.label)
                    val enabled = !editing || selected || pinned.size < 2
                    val pinnedLabel = stringResource(R.string.rp_pinned)
                    Surface(
                        onClick = {
                            if (!editing) item.run()
                            else draft = (if (selected) pinned - item.key else pinned + item.key).joinToString(",")
                        },
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
                            .testTag("quick_log_${item.key}_btn").semantics {
                                if (selected) stateDescription = pinnedLabel
                            },
                        shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val accent = when (item.key) {
                                "water" -> app.rynpace.github.ui.theme.RynpaceTheme.colors.hydrationInk
                                "ai_meal" -> colors.tertiary
                                "food" -> app.rynpace.github.ui.theme.RynpaceTheme.colors.carbsInk
                                else -> colors.primary
                            }
                            Surface(shape = RoundedCornerShape(12.dp), color = accent.copy(alpha = .1f)) {
                                Icon(item.icon, null, Modifier.padding(8.dp).size(21.dp), tint = accent)
                            }
                            Text(if (item.key == "water" && !editing) "$label  ·  $quickWaterLabel" else label,
                                modifier = Modifier.weight(1f), color = if (enabled) colors.onSurface else colors.onSurfaceVariant,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (editing) Checkbox(selected, onCheckedChange = null, enabled = enabled)
                            else if (selected) Icon(Icons.Default.PushPin, null, Modifier.size(18.dp), tint = colors.primary)
                            else Icon(Icons.Default.ChevronRight, null, tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (!editing && eatAgainItems.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(stringResource(R.string.quick_eat_again), style = MaterialTheme.typography.titleSmall)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                eatAgainItems.take(4).forEach { (name, onTap) ->
                    AssistChip(
                        onClick = onTap,
                        modifier = Modifier.heightIn(min = 48.dp),
                        label = { Text(name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                    )
                }
            }
        }
        if (!editing && dueSupplements.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(stringResource(R.string.quick_due_supplements), style = MaterialTheme.typography.titleSmall)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                dueSupplements.take(4).forEach { (name, onTake) ->
                    FilledTonalButton(
                        onClick = onTake,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("${stringResource(R.string.quick_take_pill)} $name", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
        TextButton(onClick = {
            if (editing) onSavePins(pinned.joinToString(",")) else draft = pins
            editing = !editing
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("quick_customize")) {
            Text(stringResource(if (editing) R.string.rp_done else R.string.rp_custom))
        }
    }
}

@Composable
private fun WaterChoices(
    waterChoices: Map<Int, String>,
    waterUnit: app.rynpace.github.data.preferences.WaterUnit,
    onChooseWater: (Int) -> Unit
) {
    var custom by rememberSaveable { mutableStateOf(false) }
    var amount by rememberSaveable { mutableStateOf("") }
    Text(stringResource(R.string.ux_water_title), style = MaterialTheme.typography.titleSmall)
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.35f
    if (largeText) {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            waterChoices.forEach { (ml, label) ->
                FilledTonalButton(
                    onClick = { onChooseWater(ml) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("quick_water_$ml"),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) { Text(label) }
            }
            IconButton({ custom = !custom }, Modifier.testTag("quick_log_water_btn")) {
                Icon(Icons.Default.Edit, stringResource(R.string.ux_quick_amount, waterUnit.label))
            }
        }
    } else {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            waterChoices.forEach { (ml, label) ->
                FilledTonalButton(
                    onClick = { onChooseWater(ml) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("quick_water_$ml"),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                ) { Text(label, maxLines = 1) }
            }
            IconButton({ custom = !custom }, Modifier.testTag("quick_log_water_btn")) {
                Icon(Icons.Default.Edit, stringResource(R.string.ux_quick_amount, waterUnit.label))
            }
        }
    }
    if (custom) {
        val ml = amount.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
            ?.let { app.rynpace.github.data.preferences.UnitFormatters.displayToMl(it, waterUnit) }
        OutlinedTextField(
            value = amount,
            onValueChange = { amount = it.take(8) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("quick_water_custom_input"),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
            ),
            label = { Text(stringResource(R.string.ux_quick_amount, waterUnit.label)) },
            trailingIcon = {
                IconButton({ ml?.let(onChooseWater) }, enabled = ml != null && ml in 1..5000) {
                    Icon(Icons.Default.Check, stringResource(R.string.ui_save))
                }
            }
        )
    }
}
