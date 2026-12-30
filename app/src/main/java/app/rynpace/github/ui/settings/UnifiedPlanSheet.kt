@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.rynpace.github.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.R
import app.rynpace.github.data.CalculatedNutritionTargets
import app.rynpace.github.data.DietStyle
import app.rynpace.github.data.FitnessGoal
import app.rynpace.github.data.GeneratedUnifiedPlan
import app.rynpace.github.data.TrainingEnvironment
import app.rynpace.github.data.UnifiedPlanBuilder
import app.rynpace.github.data.UnifiedPlanSpec
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.ObsidianDockBg
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald

/**
 * Shared Unified Exercise + Meal Plan configurator & live preview.
 * Used both inside Onboarding Step 3 and inside the reusable Plan Builder modal in Fuel / Train / Profile.
 */
@Composable
internal fun UnifiedPlanConfigurator(
    environment: TrainingEnvironment,
    daysPerWeek: Int,
    dietStyle: DietStyle,
    plan: GeneratedUnifiedPlan,
    onSelectEnvironment: (TrainingEnvironment) -> Unit,
    onSelectDays: (Int) -> Unit,
    onSelectDiet: (DietStyle) -> Unit,
    darkSurface: Boolean = false,
    modifier: Modifier = Modifier
) {
    val headingColor = if (darkSurface) HeroTextPrimary else MaterialTheme.colorScheme.onSurface
    val subColor = if (darkSurface) HeroTextSecondary else MaterialTheme.colorScheme.onSurfaceVariant
    val cardColor = if (darkSurface) ObsidianDockBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val borderColor = if (darkSurface) HeroBorderRim else MaterialTheme.colorScheme.outlineVariant
    val chipColors = if (darkSurface) {
        FilterChipDefaults.filterChipColors(
            containerColor = ObsidianDockBg,
            labelColor = HeroTextSecondary,
            selectedContainerColor = PlasmaMagenta.copy(alpha = 0.22f),
            selectedLabelColor = HeroTextPrimary,
            selectedLeadingIconColor = PlasmaMagenta
        )
    } else {
        FilterChipDefaults.filterChipColors()
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Training space
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.plan_builder_env_label),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = headingColor
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TrainingEnvironment.entries.forEach { env ->
                    val selected = environment == env
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectEnvironment(env) },
                        label = { Text(env.label) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                        } else null,
                        colors = chipColors,
                        modifier = Modifier.testTag("plan_env_${env.key}")
                    )
                }
            }
        }

        // 2. Days / week
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.plan_builder_days_label),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = headingColor
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(3, 4, 5, 6).forEach { days ->
                    val selected = daysPerWeek == days
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectDays(days) },
                        label = { Text(stringResource(R.string.plan_builder_days_chip, days)) },
                        colors = chipColors,
                        modifier = Modifier.testTag("plan_days_$days")
                    )
                }
            }
        }

        // 3. Nutrition style
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.plan_builder_diet_label),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = headingColor
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DietStyle.entries.forEach { style ->
                    val selected = dietStyle == style
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectDiet(style) },
                        label = { Text(style.label) },
                        leadingIcon = if (selected) {
                            { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                        } else null,
                        colors = chipColors,
                        modifier = Modifier.testTag("plan_diet_${style.key}")
                    )
                }
            }
        }

        // 4. Live generated workout split preview
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("plan_workout_preview_card")
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.FitnessCenter, null, tint = PlasmaMagenta, modifier = Modifier.size(18.dp))
                    Text(
                        text = plan.splitName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = headingColor
                    )
                }
                plan.workoutDays.forEach { day ->
                    Text(
                        text = "${day.dayOfWeek}: ${day.title} · ${day.focusSummary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = subColor
                    )
                }
            }
        }

        // 5. Live generated meal plan preview
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("plan_meal_preview_card")
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Restaurant, null, tint = ProteinEmerald, modifier = Modifier.size(18.dp))
                    Column {
                        Text(
                            text = "${plan.dietStyle.label} 7-Day Meal Plan",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = headingColor
                        )
                        Text(
                            text = stringResource(
                                R.string.plan_builder_meal_summary,
                                plan.totalMealCalories,
                                plan.totalMealProteinG
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (darkSurface) ProteinEmerald else MaterialTheme.colorScheme.primary
                        )
                    }
                }
                plan.mealSlots.forEach { meal ->
                    Text(
                        text = "${meal.slot.label}: ${meal.recipe.name} (${meal.calories} kcal · ${meal.proteinG}g P)",
                        style = MaterialTheme.typography.bodySmall,
                        color = subColor
                    )
                }
            }
        }
    }
}

@Composable
internal fun UnifiedPlanBuilderDialog(
    initialGoal: FitnessGoal,
    targets: CalculatedNutritionTargets,
    onDismiss: () -> Unit,
    onApply: (GeneratedUnifiedPlan) -> Unit
) {
    var environment by rememberSaveable { mutableStateOf(TrainingEnvironment.FULL_GYM) }
    var daysPerWeek by rememberSaveable { mutableIntStateOf(4) }
    var dietStyle by rememberSaveable { mutableStateOf(DietStyle.BALANCED) }

    val plan = remember(initialGoal, environment, daysPerWeek, dietStyle, targets) {
        UnifiedPlanBuilder.build(
            UnifiedPlanSpec(
                goal = initialGoal,
                environment = environment,
                daysPerWeek = daysPerWeek,
                dietStyle = dietStyle,
                targets = targets
            )
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(stringResource(R.string.plan_builder_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.plan_builder_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                UnifiedPlanConfigurator(
                    environment = environment,
                    daysPerWeek = daysPerWeek,
                    dietStyle = dietStyle,
                    plan = plan,
                    onSelectEnvironment = { environment = it },
                    onSelectDays = { daysPerWeek = it },
                    onSelectDiet = { dietStyle = it },
                    darkSurface = false
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(plan) },
                modifier = Modifier.testTag("plan_builder_apply_btn")
            ) {
                Text(stringResource(R.string.plan_builder_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ui_cancel))
            }
        }
    )
}
