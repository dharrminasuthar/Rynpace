package app.rynpace.github.ui.nutrition
import app.rynpace.github.data.local.MacroField
import app.rynpace.github.data.local.hasEnergy

import app.rynpace.github.R
import app.rynpace.github.ui.components.tabularNums
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.rynpace.github.data.DailyEnergy
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.LinearProgressIndicator
import app.rynpace.github.ui.components.BoundedDrawableImage
import app.rynpace.github.ui.components.ObsidianHeroCard
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DailyMacroSummaryCard(
    state: NutritionUiState,
    trainingDayBoostActive: Boolean = false,
    extraKcal: Int = 0,
    extraCarbsG: Int = 0,
    showGuestSetupBanner: Boolean = false,
    onDismissGuestBanner: () -> Unit = {},
    onConfigureTargets: () -> Unit = {}
) {
    val unknownCount = state.foodLogs.count { !it.hasEnergy }
    if (unknownCount > 0) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(16.dp)) {
                Text(if (unknownCount == state.foodLogs.size) stringResource(R.string.ux_missing)
                    else stringResource(R.string.ux_measured, state.consumedCalories), style = MaterialTheme.typography.titleLarge)
                Text(pluralStringResource(R.plurals.ux_unknown_count, unknownCount, unknownCount))
            }
        }
        return
    }
    if (!state.hasConfiguredTargets) {
        NutritionPanel(Modifier.testTag("guest_nutrition_summary_card")) {
            EnergyBanner(
                stringResource(R.string.ui_daily_fuel_logged_caps),
                stringResource(R.string.feature_daily_energy, state.consumedCalories),
                stringResource(R.string.ui_no_target_set)
            )
            if (state.exerciseCaloriesBurned > 0) {
                Text(stringResource(R.string.feature_estimated_activity, state.exerciseCaloriesBurned),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            MacroStrip(state, null)
            if (showGuestSetupBanner) {
                Row(Modifier.fillMaxWidth().testTag("guest_setup_targets_banner")) {
                    TextButton(onConfigureTargets, Modifier.testTag("guest_configure_targets_btn")) {
                        Text(stringResource(R.string.ui_set_targets))
                    }
                    TextButton(onDismissGuestBanner, Modifier.testTag("guest_dismiss_targets_btn")) {
                        Text(stringResource(R.string.ui_dismiss))
                    }
                }
            }
        }
        return
    }

    val energy = DailyEnergy.budget(state.profile.calorieTarget, extraKcal,
        state.exerciseCaloriesBurned, state.consumedCalories) ?: return
    val effectiveCalorieTarget = energy.goal
    val effectiveCarbsTargetG = state.profile.carbsTargetG + extraCarbsG
    val budget = energy.total
    val rawProgress = (state.consumedCalories.toFloat() / budget.toFloat()).coerceIn(0f, 1f)
    val remaining = energy.remaining
    NutritionPanel {
        EnergyBanner(
            stringResource(R.string.ui_daily_fuel_macros_caps),
            stringResource(R.string.rynpace_food_energy, stringResource(R.string.tracking_whole_number, state.consumedCalories), stringResource(R.string.tracking_whole_number, budget)),
            if (remaining >= 0) stringResource(R.string.feature_balance_left, remaining)
            else stringResource(R.string.feature_balance_over, kotlin.math.abs(remaining))
        )
        MacroStrip(state, effectiveCarbsTargetG)
        if (trainingDayBoostActive) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FitnessCenter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.feature_training_day_fuel, extraKcal, extraCarbsG),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (state.exerciseCaloriesBurned > 0) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EquationTerm(stringResource(R.string.tracking_goal), "$effectiveCalorieTarget", MaterialTheme.colorScheme.onSurface)
                EquationTerm(stringResource(R.string.tracking_eaten), "${state.consumedCalories}", MaterialTheme.colorScheme.secondary)
                EquationTerm(stringResource(R.string.tracking_estimated), "+${state.exerciseCaloriesBurned}", MaterialTheme.colorScheme.primary)
            }
            val expanded = rememberSaveable { mutableStateOf(false) }
            androidx.compose.material3.TextButton(
                onClick = { expanded.value = !expanded.value },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                Text(
                    stringResource(R.string.fu_budget, stringResource(R.string.feature_budget_percent, (rawProgress * 100).toInt())),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (expanded.value) Text(stringResource(R.string.feature_exercise_estimate),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(stringResource(R.string.feature_budget_percent, (rawProgress * 100).toInt()),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NutritionPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun EnergyBanner(title: String, energy: String, balance: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        Text(energy, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineMedium.tabularNums())
        Text(balance, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium.tabularNums())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MacroStrip(state: NutritionUiState, carbsTarget: Int?) {
    // Never synthesize a progress denominator for a guest or a zero target.
    val hasTargets = carbsTarget != null
    val absent = state.foodLogs.flatMap { it.missingFields.orEmpty().split(',') }.toSet()
    val extendedColors = app.rynpace.github.ui.theme.RynpaceTheme.colors
    @Composable fun meters(width: Modifier) {
        MacroMeter(stringResource(R.string.tracking_protein), state.consumedProteinG.toInt(),
            state.profile.proteinTargetG.takeIf { hasTargets }, extendedColors.proteinInk, width, MacroField.PROTEIN in absent)
        MacroMeter(stringResource(R.string.tracking_carbs), state.consumedCarbsG.toInt(),
            carbsTarget, extendedColors.carbsInk, width, MacroField.CARBS in absent)
        MacroMeter(stringResource(R.string.tracking_fat), state.consumedFatG.toInt(),
            state.profile.fatTargetG.takeIf { hasTargets }, extendedColors.fatInk, width, MacroField.FAT in absent)
    }
    if (LocalDensity.current.fontScale > 1.25f) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { meters(Modifier.fillMaxWidth()) }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { meters(Modifier.weight(1f)) }
    }
}

@Composable
private fun MacroMeter(label: String, grams: Int, target: Int?, accent: Color, modifier: Modifier, incomplete: Boolean) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Text(if (incomplete) stringResource(R.string.ux_incomplete) else if (target == null) stringResource(R.string.rynpace_grams, grams)
                else stringResource(R.string.feature_macro_progress, grams, target),
            style = MaterialTheme.typography.labelLarge.tabularNums(), color = MaterialTheme.colorScheme.onSurface)
        if (!incomplete && target != null && target > 0) {
            app.rynpace.github.ui.components.RynpaceAnimatedBar(
                progress = (grams.toFloat() / target).coerceIn(0f, 1f),
                color = accent,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                height = 7.dp
            )
        }
    }
}

@Composable
private fun EquationTerm(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFamily = TelemetryMonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = valueColor
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun FuelPrimaryActionsRow(
    onAddFood: () -> Unit,
    onScanBarcode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val stack = LocalDensity.current.fontScale >= 1.35f
    if (stack) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onAddFood,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("search_foods_button")
            ) {
                Text(stringResource(R.string.ux_meal_add), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            androidx.compose.material3.FilledTonalButton(
                onClick = onScanBarcode,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("fuel_direct_scan_button"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.fu_scan_barcode), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onAddFood,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .testTag("search_foods_button")
            ) {
                Text(stringResource(R.string.ux_meal_add), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            androidx.compose.material3.FilledTonalButton(
                onClick = onScanBarcode,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .testTag("fuel_direct_scan_button"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = androidx.compose.material.icons.Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.fu_scan_barcode), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

