package app.rynpace.github.ui.wellness

import app.rynpace.github.ui.categoryLabel
import app.rynpace.github.R
import androidx.compose.ui.res.stringResource
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.CoreMetricDomain

@Composable
internal fun AddHabitDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Activity") }
    var target by remember { mutableStateOf("Daily") }
    val categories = listOf("Activity", "Recovery", "Nutrition")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_add_daily_habit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (name.isBlank()) {
                    val examples = listOf(R.string.ux_habit_1, R.string.ux_habit_2, R.string.ux_habit_3)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(examples) { id ->
                            val label = stringResource(id)
                            FilterChip(selected = false, onClick = {
                                category = categories[examples.indexOf(id)]
                                name = label
                            }, label = { Text(label) })
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.ui_habit_name)) },
                    placeholder = { Text(stringResource(R.string.ui_e_g_15_min_evening_mobility)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(categoryLabel(cat)) })
                    }
                }
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it },
                    label = { Text(stringResource(R.string.ui_target_note)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name, category, target) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.ui_add)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
        }
    )
}

@Composable
internal fun ReadinessCheckInDialog(
    existing: app.rynpace.github.data.local.ReadinessLogEntity?,
    onDismiss: () -> Unit,
    onSave: (Int, Int, Int, Int, String) -> Unit
) {
    var sleep by rememberSaveable { mutableFloatStateOf(existing?.sleepQuality?.toFloat() ?: 0f) }
    var energy by rememberSaveable { mutableFloatStateOf(existing?.energyLevel?.toFloat() ?: 0f) }
    var soreness by rememberSaveable { mutableFloatStateOf(existing?.sorenessLevel?.toFloat() ?: 0f) }
    var stress by rememberSaveable { mutableFloatStateOf(existing?.stressLevel?.toFloat() ?: 0f) }
    var notes by rememberSaveable { mutableStateOf(existing?.notes ?: "") }

    val answered = listOf(sleep, energy, soreness, stress).all { it in 1f..5f }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_morning_readiness_check_in)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.ux_answers),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                ReadinessSliderRow(stringResource(R.string.tracking_sleep), sleep) { sleep = it }
                ReadinessSliderRow(stringResource(R.string.tracking_energy), energy) { energy = it }
                ReadinessSliderRow(stringResource(R.string.tracking_soreness), soreness) { soreness = it }
                ReadinessSliderRow(stringResource(R.string.tracking_stress), stress) { stress = it }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.ui_notes_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = answered,
                onClick = {
                    onSave(sleep.roundToInt(), energy.roundToInt(), soreness.roundToInt(), stress.roundToInt(), notes)
                }
            ) {
                Text(stringResource(R.string.ui_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
        }
    )
}

@Composable
private fun ReadinessSliderRow(label: String, value: Float, onChange: (Float) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(if (value == 0f) stringResource(R.string.ux_unanswered)
                else stringResource(R.string.feature_rating, value.roundToInt()), style = MaterialTheme.typography.labelSmall)
        }
        Row(Modifier.fillMaxWidth()) {
            for (rating in 1..5) {
                val description = stringResource(R.string.ux_rating, label, rating)
                androidx.compose.material3.IconToggleButton(
                    checked = value == rating.toFloat(), onCheckedChange = { onChange(rating.toFloat()) },
                    modifier = Modifier.weight(1f).semantics { contentDescription = description }
                ) {
                    Text(rating.toString(), color = if (value == rating.toFloat()) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (value == rating.toFloat()) FontWeight.Black else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
internal fun EditStepGoalDialog(
    currentGoal: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    var input by remember { mutableStateOf(currentGoal.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_daily_step_goal)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.filter { ch -> ch.isDigit() } },
                label = { Text(stringResource(R.string.ui_steps_per_day)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { input.toIntOrNull()?.let(onSave) },
                enabled = (input.toIntOrNull() ?: 0) >= 1000
            ) {
                Text(stringResource(R.string.ui_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
        }
    )
}
