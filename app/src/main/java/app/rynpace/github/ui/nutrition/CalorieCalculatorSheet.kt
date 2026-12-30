package app.rynpace.github.ui.nutrition

import app.rynpace.github.ui.ScrollableFormDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.ActivityLevel
import app.rynpace.github.data.BiologicalSex
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.FitnessGoal
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.preferences.LengthUnit
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.ProteinEmerald
import java.util.Locale
import kotlin.math.roundToInt

private data class MacroSplitPreset(
    val label: String,
    val proteinPct: Int,
    val carbsPct: Int,
    val fatPct: Int
)

/**
 * Pure unit-aware input formatting, parsing, and canonical-precision preservation helper
 * for [CalorieCalculatorSheet] (#97).
 */
object CalorieCalculatorHelper {
    const val MIN_WEIGHT_KG = 30.0
    const val MAX_WEIGHT_KG = 250.0
    const val MIN_HEIGHT_CM = 120.0
    const val MAX_HEIGHT_CM = 240.0
    const val MIN_AGE_YEARS = 14
    const val MAX_AGE_YEARS = 100

    fun formatDecimalClean(value: Double): String {
        val rounded = (value * 10.0).roundToInt() / 10.0
        return if (rounded % 1.0 == 0.0) {
            rounded.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", rounded)
        }
    }

    fun formatWeightInput(weightKg: Double, weightUnit: WeightUnit): String =
        formatDecimalClean(UnitFormatters.kgToDisplay(weightKg, weightUnit))

    fun formatHeightInput(heightCm: Double, lengthUnit: LengthUnit): String =
        formatDecimalClean(UnitFormatters.cmToDisplay(heightCm, lengthUnit))

    fun parseDecimalInput(raw: String): Double? =
        raw.trim().replace(",", ".").toDoubleOrNull()?.takeIf { it.isFinite() }

    /**
     * Resolves canonical weight in kg.
     * When [wasEdited] is false, returns the exact [originalWeightKg] without display rounding drift.
     * When [wasEdited] is true, parses in [weightUnit] and returns null if blank/invalid/out-of-range.
     */
    fun resolveCanonicalWeightKg(
        rawInput: String,
        wasEdited: Boolean,
        originalWeightKg: Double,
        weightUnit: WeightUnit
    ): Double? {
        if (!wasEdited) return originalWeightKg.coerceIn(MIN_WEIGHT_KG, MAX_WEIGHT_KG)
        val parsed = parseDecimalInput(rawInput) ?: return null
        val canonicalKg = UnitFormatters.displayToKg(parsed, weightUnit)
        return canonicalKg.takeIf { it in MIN_WEIGHT_KG..MAX_WEIGHT_KG }
    }

    /**
     * Resolves canonical height in cm.
     * When [wasEdited] is false, returns the exact [originalHeightCm] without display rounding drift.
     * When [wasEdited] is true, parses in [lengthUnit] and returns null if blank/invalid/out-of-range.
     */
    fun resolveCanonicalHeightCm(
        rawInput: String,
        wasEdited: Boolean,
        originalHeightCm: Double,
        lengthUnit: LengthUnit
    ): Double? {
        if (!wasEdited) return originalHeightCm.coerceIn(MIN_HEIGHT_CM, MAX_HEIGHT_CM)
        val parsed = parseDecimalInput(rawInput) ?: return null
        val canonicalCm = UnitFormatters.displayToCm(parsed, lengthUnit)
        return canonicalCm.takeIf { it in MIN_HEIGHT_CM..MAX_HEIGHT_CM }
    }

    fun resolveAgeYears(
        rawInput: String,
        wasEdited: Boolean,
        originalAgeYears: Int
    ): Int? {
        if (!wasEdited) return originalAgeYears.coerceIn(MIN_AGE_YEARS, MAX_AGE_YEARS)
        val parsed = rawInput.trim().toIntOrNull() ?: return null
        return parsed.takeIf { it in MIN_AGE_YEARS..MAX_AGE_YEARS }
    }

    fun weightRangeHint(weightUnit: WeightUnit): String {
        val min = formatDecimalClean(UnitFormatters.kgToDisplay(MIN_WEIGHT_KG, weightUnit))
        val max = formatDecimalClean(UnitFormatters.kgToDisplay(MAX_WEIGHT_KG, weightUnit))
        return "$min–$max ${weightUnit.label}"
    }

    fun heightRangeHint(lengthUnit: LengthUnit): String {
        val min = formatDecimalClean(UnitFormatters.cmToDisplay(MIN_HEIGHT_CM, lengthUnit))
        val max = formatDecimalClean(UnitFormatters.cmToDisplay(MAX_HEIGHT_CM, lengthUnit))
        return "$min–$max ${lengthUnit.label}"
    }

    fun formatWaterPreview(waterMl: Int, waterUnit: WaterUnit): String =
        UnitFormatters.formatWater(waterMl, waterUnit)
}

@Composable
fun CalorieCalculatorSheet(
    currentProfile: NutritionProfileEntity,
    hasSavedTargets: Boolean = true,
    weightUnit: WeightUnit = WeightUnit.KG,
    lengthUnit: LengthUnit = LengthUnit.CM,
    waterUnit: WaterUnit = WaterUnit.ML,
    hasPersonalInputs: Boolean = hasSavedTargets,
    onSaveDetails: ((Double, Double, Int, BiologicalSex, ActivityLevel, FitnessGoal) -> Unit)? = null,
    onApplyTargets: (
        weightKg: Double,
        heightCm: Double,
        ageYears: Int,
        sex: BiologicalSex,
        activity: ActivityLevel,
        goal: FitnessGoal,
        proteinPct: Int,
        carbsPct: Int,
        fatPct: Int
    ) -> Unit
) {
    var canonicalWeightKg by androidx.compose.runtime.saveable.rememberSaveable(currentProfile.weightKg) {
        androidx.compose.runtime.mutableDoubleStateOf(currentProfile.weightKg.coerceIn(CalorieCalculatorHelper.MIN_WEIGHT_KG, CalorieCalculatorHelper.MAX_WEIGHT_KG))
    }
    var canonicalHeightCm by androidx.compose.runtime.saveable.rememberSaveable(currentProfile.heightCm) {
        androidx.compose.runtime.mutableDoubleStateOf(currentProfile.heightCm.coerceIn(CalorieCalculatorHelper.MIN_HEIGHT_CM, CalorieCalculatorHelper.MAX_HEIGHT_CM))
    }
    var weightInput by androidx.compose.runtime.saveable.rememberSaveable(currentProfile.weightKg, weightUnit) {
        mutableStateOf(if (!hasPersonalInputs) "" else CalorieCalculatorHelper.formatWeightInput(canonicalWeightKg, weightUnit))
    }
    var heightInput by androidx.compose.runtime.saveable.rememberSaveable(currentProfile.heightCm, lengthUnit) {
        mutableStateOf(if (!hasPersonalInputs) "" else CalorieCalculatorHelper.formatHeightInput(canonicalHeightCm, lengthUnit))
    }
    var weightEdited by androidx.compose.runtime.saveable.rememberSaveable(currentProfile.weightKg) { mutableStateOf(false) }
    var heightEdited by androidx.compose.runtime.saveable.rememberSaveable(currentProfile.heightCm) { mutableStateOf(false) }
    var ageInput by androidx.compose.runtime.saveable.rememberSaveable(currentProfile.ageYears) { mutableStateOf(if (hasPersonalInputs) currentProfile.ageYears.toString() else "") }
    var ageEdited by androidx.compose.runtime.saveable.rememberSaveable(currentProfile.ageYears) { mutableStateOf(false) }
    var sex by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(BiologicalSex.fromKey(currentProfile.sex)) }
    var activity by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ActivityLevel.fromKey(currentProfile.activityLevel)) }
    var goal by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(FitnessGoal.fromKey(currentProfile.goalType)) }

    // When preferred units change while open, re-render the current canonical values cleanly
    // without introducing rounding drift into the canonical values or derived targets.
    LaunchedEffect(weightUnit) {
        if (hasPersonalInputs || weightInput.isNotEmpty()) weightInput = CalorieCalculatorHelper.formatWeightInput(canonicalWeightKg, weightUnit)
        weightEdited = false
    }
    LaunchedEffect(lengthUnit) {
        if (hasPersonalInputs || heightInput.isNotEmpty()) heightInput = CalorieCalculatorHelper.formatHeightInput(canonicalHeightCm, lengthUnit)
        heightEdited = false
    }

    val macroPresets = remember {
        listOf(
            MacroSplitPreset("Balanced (30/45/25)", 30, 45, 25),
            MacroSplitPreset("High Protein (35/40/25)", 35, 40, 25),
            MacroSplitPreset("Endurance (25/55/20)", 25, 55, 20),
            MacroSplitPreset("Lower Carb (35/30/35)", 35, 30, 35)
        )
    }
    var selectedPreset by remember { mutableStateOf(macroPresets.first()) }

    val resolvedWeightKg = CalorieCalculatorHelper.resolveCanonicalWeightKg(
        rawInput = weightInput,
        wasEdited = weightEdited,
        originalWeightKg = canonicalWeightKg,
        weightUnit = weightUnit
    )
    val resolvedHeightCm = CalorieCalculatorHelper.resolveCanonicalHeightCm(
        rawInput = heightInput,
        wasEdited = heightEdited,
        originalHeightCm = canonicalHeightCm,
        lengthUnit = lengthUnit
    )
    val resolvedAgeYears = CalorieCalculatorHelper.resolveAgeYears(
        rawInput = ageInput,
        wasEdited = ageEdited,
        originalAgeYears = currentProfile.ageYears
    )

    val weightError = weightEdited && resolvedWeightKg == null
    val heightError = heightEdited && resolvedHeightCm == null
    val ageError = ageEdited && resolvedAgeYears == null
    val inputsValid = weightInput.isNotBlank() && heightInput.isNotBlank() && ageInput.isNotBlank() && resolvedWeightKg != null && resolvedHeightCm != null && resolvedAgeYears != null

    val previewWeightKg = resolvedWeightKg ?: canonicalWeightKg
    val previewHeightCm = resolvedHeightCm ?: canonicalHeightCm
    val previewAgeYears = resolvedAgeYears ?: currentProfile.ageYears.coerceIn(
        CalorieCalculatorHelper.MIN_AGE_YEARS,
        CalorieCalculatorHelper.MAX_AGE_YEARS
    )

    var review by remember(currentProfile, hasSavedTargets, weightUnit, lengthUnit) { mutableStateOf(false) }
    val calculated = remember(previewWeightKg, previewHeightCm, previewAgeYears, sex, activity, goal, selectedPreset) {
        CoreMetricDomain.calculateTargets(
            weightKg = previewWeightKg,
            heightCm = previewHeightCm,
            ageYears = previewAgeYears,
            sex = sex,
            activity = activity,
            goal = goal,
            proteinPct = selectedPreset.proteinPct,
            carbsPct = selectedPreset.carbsPct,
            fatPct = selectedPreset.fatPct
        )
    }

    if (review && inputsValid) {
        ScrollableFormDialog(
            onDismissRequest = { review = false },
            title = { Text(if (hasSavedTargets) "Replace current targets?" else "Save these targets?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Calculated ${CoreMetricDomain.todayDateKey()} with Mifflin-St Jeor. Estimates depend on your inputs.")
                    Text("$weightInput ${weightUnit.label} · $heightInput ${lengthUnit.label} · $ageInput years · ${sex.label}")
                    Text("${activity.label} × ${activity.multiplier} · ${goal.label} · ${selectedPreset.label}")
                    if (hasSavedTargets) {
                        Text("Current daily targets")
                        Text("${currentProfile.calorieTarget} kcal · P ${currentProfile.proteinTargetG} g · C ${currentProfile.carbsTargetG} g · F ${currentProfile.fatTargetG} g · " +
                            CalorieCalculatorHelper.formatWaterPreview(currentProfile.waterTargetMl, waterUnit))
                    }
                    Text("Proposed daily targets")
                    Text("${calculated.targetCalories} kcal · P ${calculated.proteinG} g · C ${calculated.carbsG} g · F ${calculated.fatG} g · " +
                        CalorieCalculatorHelper.formatWaterPreview(calculated.waterMl, waterUnit))
                    Text("This replaces any manual targets and calculator inputs. Saved diary entries stay unchanged.")
                }
            },
            dismissButton = { TextButton(onClick = { review = false }, modifier = Modifier.testTag("cancel_targets")) { Text("Keep editing") } },
            confirmButton = {
                Button(onClick = {
                    if (review) {
                        review = false
                        onApplyTargets(previewWeightKg, previewHeightCm, previewAgeYears, sex, activity, goal,
                            selectedPreset.proteinPct, selectedPreset.carbsPct, selectedPreset.fatPct)
                    }
                }, modifier = Modifier.testTag("confirm_targets")) { Text("Save targets") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Calorie & Macro Calculator",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Powered by Mifflin-St Jeor BMR & TDEE in ${weightUnit.label} and ${lengthUnit.label}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (!inputsValid) {
            Text("Enter weight, height and age to calculate an estimate. Review sex, activity, goal and macro split before applying.")
        }
        if (inputsValid) Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Daily Target", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${calculated.targetCalories} kcal",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("calorie_calc_target_kcal")
                        )
                    }
                    Column {
                        Text("BMR / TDEE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${calculated.bmrKcal} / ${calculated.tdeeKcal} kcal",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Protein ${calculated.proteinG}g", style = MaterialTheme.typography.labelMedium, color = ProteinEmerald)
                    Text("Carbs ${calculated.carbsG}g", style = MaterialTheme.typography.labelMedium, color = CarbsAmber)
                    Text("Fat ${calculated.fatG}g", style = MaterialTheme.typography.labelMedium, color = FatRose)
                    Text(
                        text = "Water ${CalorieCalculatorHelper.formatWaterPreview(calculated.waterMl, waterUnit)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = HydrationSky,
                        modifier = Modifier.testTag("calorie_calc_water_preview")
                    )
                }
            }
        }

        // Unit-Aware Body Inputs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = weightInput,
                onValueChange = { next ->
                    weightInput = next
                    weightEdited = true
                    CalorieCalculatorHelper.resolveCanonicalWeightKg(
                        rawInput = next,
                        wasEdited = true,
                        originalWeightKg = canonicalWeightKg,
                        weightUnit = weightUnit
                    )?.let { canonicalWeightKg = it }
                },
                label = { Text("Weight (${weightUnit.label})") },
                isError = weightError,
                supportingText = if (weightError) {
                    { Text(CalorieCalculatorHelper.weightRangeHint(weightUnit)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .weight(1f)
                    .testTag("calorie_calc_weight_input"),
                shape = RoundedCornerShape(12.dp)
            )
            OutlinedTextField(
                value = heightInput,
                onValueChange = { next ->
                    heightInput = next
                    heightEdited = true
                    CalorieCalculatorHelper.resolveCanonicalHeightCm(
                        rawInput = next,
                        wasEdited = true,
                        originalHeightCm = canonicalHeightCm,
                        lengthUnit = lengthUnit
                    )?.let { canonicalHeightCm = it }
                },
                label = { Text("Height (${lengthUnit.label})") },
                isError = heightError,
                supportingText = if (heightError) {
                    { Text(CalorieCalculatorHelper.heightRangeHint(lengthUnit)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .weight(1f)
                    .testTag("calorie_calc_height_input"),
                shape = RoundedCornerShape(12.dp)
            )
            OutlinedTextField(
                value = ageInput,
                onValueChange = { next ->
                    ageInput = next.filter { ch -> ch.isDigit() }
                    ageEdited = true
                },
                label = { Text("Age") },
                isError = ageError,
                supportingText = if (ageError) {
                    { Text("${CalorieCalculatorHelper.MIN_AGE_YEARS}–${CalorieCalculatorHelper.MAX_AGE_YEARS}") }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(0.8f)
                    .testTag("calorie_calc_age_input"),
                shape = RoundedCornerShape(12.dp)
            )
        }

        // Sex Selector
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BiologicalSex.entries.forEach { option ->
                FilterChip(
                    selected = sex == option,
                    onClick = { sex = option },
                    label = { Text(option.label) }
                )
            }
        }

        Text("Activity Level", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ActivityLevel.entries) { level ->
                FilterChip(
                    selected = activity == level,
                    onClick = { activity = level },
                    label = { Text(level.label) }
                )
            }
        }

        Text("Goal Adjustment", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(FitnessGoal.entries) { option ->
                FilterChip(
                    selected = goal == option,
                    onClick = { goal = option },
                    label = { Text(option.label) }
                )
            }
        }

        Text("Macro Split", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(macroPresets) { preset ->
                FilterChip(
                    selected = selectedPreset == preset,
                    onClick = { selectedPreset = preset },
                    label = { Text(preset.label) }
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        if (onSaveDetails != null) {
            androidx.compose.material3.OutlinedButton(
                onClick = { onSaveDetails(previewWeightKg, previewHeightCm, previewAgeYears, sex, activity, goal) },
                enabled = inputsValid, modifier = Modifier.fillMaxWidth().testTag("profile_save_details")
            ) { Text("Save details and keep current targets") }
        }
        Button(
            onClick = {
                review = true
            },
            enabled = inputsValid,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("apply_calorie_targets_button"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Review daily targets", style = MaterialTheme.typography.titleSmall)
        }
    }
}
