package app.rynpace.github.ui.nutrition

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.AdaptiveTdeeReport
import app.rynpace.github.data.CycleGuidanceSnapshot
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.SleepViolet
import java.util.Locale
import kotlin.math.abs

@Composable
fun AdaptiveTdeeCoachCard(
    report: AdaptiveTdeeReport,
    weightUnit: WeightUnit,
    onApplyTargets: (AdaptiveTdeeReport) -> Unit,
    modifier: Modifier = Modifier
) {
    val confidenceColor = when (report.confidenceLabel) {
        "High" -> ProteinEmerald
        "Medium" -> CarbsAmber
        else -> MaterialTheme.colorScheme.primary
    }
    val deltaText = when {
        report.deltaKcal > 25 -> "+${report.deltaKcal} kcal"
        report.deltaKcal < -25 -> "${report.deltaKcal} kcal"
        else -> "On Target"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("adaptive_tdee_coach_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, confidenceColor.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoGraph,
                        contentDescription = null,
                        tint = confidenceColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Adaptive Weekly TDEE Coach",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Empirical expenditure from 14d intake + EMA weight",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = confidenceColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = report.confidenceLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = confidenceColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Est. TDEE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${report.estimatedTdeeKcal} kcal",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Recommended", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${report.recommendedCalorieTarget} kcal",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Shift", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = deltaText,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = confidenceColor
                        )
                    }
                }
            }

            val trendSummary = buildString {
                report.trendWeightKg?.let {
                    append("EMA Trend: ${UnitFormatters.formatWeight(it, weightUnit, 1)}")
                }
                report.weeklyWeightRateKg?.let { rate ->
                    val sign = if (rate >= 0) "+" else "-"
                    append(" ($sign${UnitFormatters.formatWeight(abs(rate), weightUnit, 2)}/wk)")
                }
                append(" • ${report.loggedFoodDays14d}/14 food days • ${report.weighInDays14d} weigh-ins")
            }
            Text(
                text = trendSummary,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = report.explanation,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Macros: ${report.proteinTargetG}P • ${report.carbsTargetG}C • ${report.fatTargetG}F",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = { onApplyTargets(report) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("apply_adaptive_tdee_btn"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Apply Targets")
                }
            }
        }
    }
}

@Composable
fun CycleFuelContextBanner(
    guidance: CycleGuidanceSnapshot,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cycle_fuel_context_banner"),
        shape = RoundedCornerShape(16.dp),
        color = SleepViolet.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, SleepViolet.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Default.WaterDrop,
                contentDescription = null,
                tint = SleepViolet,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val bufferLabel = if (guidance.phase.lutealKcalBuffer > 0) {
                    " • +${guidance.phase.lutealKcalBuffer} kcal metabolic buffer"
                } else ""
                Text(
                    text = "${guidance.phase.label} (Day ${guidance.dayOfCycle})$bufferLabel",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = SleepViolet
                )
                Text(
                    text = guidance.phase.nutritionGuidance,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun MealPrepBatchSplitterCard(
    onOpenSplitter: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Kitchen,
                    contentDescription = null,
                    tint = ProteinEmerald,
                    modifier = Modifier.size(24.dp)
                )
                Column {
                    Text(
                        text = "Meal-Prep Batch Divider",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Cook one big pot, split macros across containers & push ingredients to groceries",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(
                onClick = onOpenSplitter,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("open_batch_splitter_btn"),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Text("Split Pot")
            }
        }
    }
}

@Composable
fun MealPrepBatchSplitterDialog(
    onDismiss: () -> Unit,
    initialSlot: MealSlot = MealSlot.LUNCH,
    onConfirm: (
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
        totalGrams: Double?
    ) -> Unit
) {
    var name by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("Chicken & Rice Prep Bowl") }
    var batchMass by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val grams = batchMass.trim().replace(',', '.').toDoubleOrNull()
    var totalKcalText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("2800") }
    var totalProteinText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("240") }
    var totalCarbsText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("310") }
    var totalFatText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("60") }
    var containers by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(5) }
    var selectedSlot by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialSlot) }
    var ingredients by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("Chicken breast, Jasmine rice, Broccoli, Olive oil") }
    var saveRecipe by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    var addGroceries by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    val totalKcal = totalKcalText.toDoubleOrNull() ?: 0.0
    val totalP = totalProteinText.toDoubleOrNull() ?: 0.0
    val totalC = totalCarbsText.toDoubleOrNull() ?: 0.0
    val totalF = totalFatText.toDoubleOrNull() ?: 0.0
    val safeContainers = containers.coerceIn(1, 20)
    val massValid = batchMass.isBlank() || (grams != null && grams.isFinite() && grams >= safeContainers)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Meal-Prep Batch Portion Divider") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Batch Dish Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Split into containers: $safeContainers", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(2, 3, 4, 5, 6, 8, 10)) { n ->
                        FilterChip(
                            selected = containers == n,
                            onClick = { containers = n },
                            label = { Text("$n") }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = totalKcalText,
                        onValueChange = { totalKcalText = it },
                        label = { Text("Total kcal") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = totalProteinText,
                        onValueChange = { totalProteinText = it },
                        label = { Text("Total P (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = totalCarbsText,
                        onValueChange = { totalCarbsText = it },
                        label = { Text("Total C (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = totalFatText,
                        onValueChange = { totalFatText = it },
                        label = { Text("Total F (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ProteinEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Per Container (1/$safeContainers)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = ProteinEmerald
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.0f kcal • %.0fg P • %.0fg C • %.0fg F",
                                totalKcal / safeContainers,
                                totalP / safeContainers,
                                totalC / safeContainers,
                                totalF / safeContainers
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }

                OutlinedTextField(
                    value = batchMass,
                    onValueChange = { batchMass = it },
                    singleLine = true,
                    label = { Text("Cooked batch weight in grams (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = !massValid,
                    supportingText = {
                        Text(when {
                            !massValid -> "Enter a valid weight of at least 1 gram per portion."
                            grams == null -> "Weight unknown. Only nutrient totals will be saved."
                            else -> String.format((androidx.compose.ui.platform.LocalConfiguration.current.locales[0] ?: java.util.Locale.ROOT), "%.1f g per portion", grams / safeContainers)
                        })
                    },
                    modifier = Modifier.fillMaxWidth().testTag("batch_weight_input")
                )
                Text("Log 1 portion to meal slot:", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MealSlot.entries) { slot ->
                        FilterChip(
                            selected = selectedSlot == slot,
                            onClick = { selectedSlot = slot },
                            label = { Text(slot.label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = ingredients,
                    onValueChange = { ingredients = it },
                    label = { Text("Ingredients (comma-separated)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = saveRecipe, onCheckedChange = { saveRecipe = it })
                    Text("Save as reusable recipe", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = addGroceries, onCheckedChange = { addGroceries = it })
                    Text("Add ingredients to Grocery List", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        name,
                        totalKcal,
                        totalP,
                        totalC,
                        totalF,
                        safeContainers,
                        selectedSlot,
                        saveRecipe,
                        ingredients,
                        addGroceries,
                        grams
                    )
                },
                enabled = massValid,
                modifier = Modifier.testTag("batch_splitter_submit_btn")
            ) {
                Text("Log 1 Portion")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
