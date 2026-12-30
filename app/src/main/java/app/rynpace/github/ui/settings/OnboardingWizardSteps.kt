package app.rynpace.github.ui.settings

import androidx.compose.foundation.layout.widthIn
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Female
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Male
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.data.ActivityLevel
import app.rynpace.github.data.BiologicalSex
import app.rynpace.github.data.CalculatedNutritionTargets
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.theme.AlabasterCanvas
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.DarkBorder
import app.rynpace.github.ui.theme.DarkCanvas
import app.rynpace.github.ui.theme.DarkSurface
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroObsidianEnd
import app.rynpace.github.ui.theme.HeroObsidianMid
import app.rynpace.github.ui.theme.HeroObsidianStart
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.MidnightInk
import app.rynpace.github.ui.theme.ObsidianDockBg
import app.rynpace.github.ui.theme.OnPlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaCrimsonLight
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaMagentaFill
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.PureWhiteSurface
import app.rynpace.github.ui.theme.SlateBorder
import app.rynpace.github.ui.theme.SlateSecondaryInk
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Unit-aware stepper and slider snapping rules for onboarding biometrics (#97).
 * Steps height by 1 inch in imperial mode (1 cm in metric) and weight by 1 lb in imperial mode (0.5 kg in metric).
 */
object OnboardingUnitStepper {
    const val MIN_HEIGHT_CM = 140.0
    const val MAX_HEIGHT_CM = 215.0
    const val MIN_WEIGHT_KG = 40.0
    const val MAX_WEIGHT_KG = 160.0
    const val MIN_GOAL_WEIGHT_KG = 38.0
    const val MAX_GOAL_WEIGHT_KG = 170.0
    private const val CM_PER_INCH = 2.54

    fun stepHeightCm(currentCm: Double, deltaSteps: Int, useImperial: Boolean): Double {
        return if (useImperial) {
            val nextInches = (currentCm / CM_PER_INCH).roundToInt() + deltaSteps
            (nextInches * CM_PER_INCH).coerceIn(MIN_HEIGHT_CM, MAX_HEIGHT_CM)
        } else {
            (currentCm.roundToInt() + deltaSteps).toDouble().coerceIn(MIN_HEIGHT_CM, MAX_HEIGHT_CM)
        }
    }

    fun snapHeightSliderCm(rawCm: Double, useImperial: Boolean): Double {
        return if (useImperial) {
            ((rawCm / CM_PER_INCH).roundToInt() * CM_PER_INCH).coerceIn(MIN_HEIGHT_CM, MAX_HEIGHT_CM)
        } else {
            rawCm.roundToInt().toDouble().coerceIn(MIN_HEIGHT_CM, MAX_HEIGHT_CM)
        }
    }

    fun stepWeightKg(
        currentKg: Double,
        deltaSteps: Int,
        useImperial: Boolean,
        minKg: Double = MIN_WEIGHT_KG,
        maxKg: Double = MAX_WEIGHT_KG
    ): Double {
        return if (useImperial) {
            val nextLb = UnitFormatters.kgToDisplay(currentKg, WeightUnit.LB).roundToInt() + deltaSteps
            UnitFormatters.displayToKg(nextLb.toDouble(), WeightUnit.LB).coerceIn(minKg, maxKg)
        } else {
            val nextHalf = (currentKg * 2.0).roundToInt() + deltaSteps
            (nextHalf / 2.0).coerceIn(minKg, maxKg)
        }
    }

    fun snapWeightSliderKg(
        rawKg: Double,
        useImperial: Boolean,
        minKg: Double = MIN_WEIGHT_KG,
        maxKg: Double = MAX_WEIGHT_KG
    ): Double {
        return if (useImperial) {
            val snappedLb = UnitFormatters.kgToDisplay(rawKg, WeightUnit.LB).roundToInt()
            UnitFormatters.displayToKg(snappedLb.toDouble(), WeightUnit.LB).coerceIn(minKg, maxKg)
        } else {
            ((rawKg * 2.0).roundToInt() / 2.0).coerceIn(minKg, maxKg)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BiometricSetupStep(
    useImperial: Boolean,
    biologicalSex: BiologicalSex,
    ageYears: Int,
    heightCm: Double,
    weightKg: Double,
    goalWeightKg: Double,
    activityLevel: ActivityLevel,
    liveTargets: CalculatedNutritionTargets,
    onSelectImperial: (Boolean) -> Unit,
    onSelectSex: (BiologicalSex) -> Unit,
    onAgeChange: (Int) -> Unit,
    onHeightCmChange: (Double) -> Unit,
    onWeightKgChange: (Double) -> Unit,
    onGoalWeightKgChange: (Double) -> Unit,
    onSelectActivity: (ActivityLevel) -> Unit
) {
    val weightUnit = if (useImperial) WeightUnit.LB else WeightUnit.KG
    val waterUnit = if (useImperial) WaterUnit.OZ else WaterUnit.ML
    val bmi = (weightKg / (heightCm / 100.0).pow(2.0)).coerceIn(12.0, 55.0)
    val bmiLabel = when {
        bmi < 18.5 -> "Lean"
        bmi < 25.0 -> "Healthy"
        bmi < 30.0 -> "Athletic / Over"
        else -> "High"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (useScrollingWizard()) Modifier else Modifier.verticalScroll(rememberScrollState()))
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Body metrics",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Dial in your body metrics",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.ux_body_estimate),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Measurement Units Segmented Selector
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                UnitPillSegment(
                    label = "Metric (kg · cm)",
                    selected = !useImperial,
                    onClick = { onSelectImperial(false) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("onboarding_metric_chip")
                )
                UnitPillSegment(
                    label = "Imperial (lb · ft)",
                    selected = useImperial,
                    onClick = { onSelectImperial(true) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("onboarding_imperial_chip")
                )
            }
        }

        // Biological Sex & Calorie Baseline
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BiometricSexCard(
                label = "Male",
                subtitle = "Calorie & macro baseline",
                icon = Icons.Default.Male,
                selected = biologicalSex == BiologicalSex.MALE,
                onClick = { onSelectSex(BiologicalSex.MALE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("onboarding_male_chip")
            )
            BiometricSexCard(
                label = "Female",
                subtitle = "Calorie & macro baseline",
                icon = Icons.Default.Female,
                selected = biologicalSex == BiologicalSex.FEMALE,
                onClick = { onSelectSex(BiologicalSex.FEMALE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("onboarding_female_chip")
            )
        }

        val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
        val colors = MaterialTheme.colorScheme

        // Age Slider & Stepper
        BiometricMetricCard(
            icon = Icons.Default.Person,
            accent = HydrationSky,
            title = "Age",
            valueText = "$ageYears yrs",
            sliderValue = ageYears.toFloat(),
            valueRange = 16f..85f,
            onSliderChange = { onAgeChange(it.roundToInt()) },
            onDecrement = { onAgeChange((ageYears - 1).coerceIn(16, 85)) },
            onIncrement = { onAgeChange((ageYears + 1).coerceIn(16, 85)) },
            minusTag = "onboarding_age_minus",
            plusTag = "onboarding_age_plus",
            sliderTag = "onboarding_age_slider"
        )

        // Height Slider & Stepper
        val heightDisplay = if (useImperial) {
            val totalInches = (heightCm / 2.54).roundToInt()
            val feet = totalInches / 12
            val inches = totalInches % 12
            "$feet'$inches\""
        } else {
            "${heightCm.roundToInt()} cm"
        }
        BiometricMetricCard(
            icon = Icons.Default.Height,
            accent = ProteinEmerald,
            title = "Height",
            valueText = heightDisplay,
            sliderValue = heightCm.toFloat(),
            valueRange = OnboardingUnitStepper.MIN_HEIGHT_CM.toFloat()..OnboardingUnitStepper.MAX_HEIGHT_CM.toFloat(),
            onSliderChange = {
                onHeightCmChange(OnboardingUnitStepper.snapHeightSliderCm(it.toDouble(), useImperial))
            },
            onDecrement = {
                onHeightCmChange(OnboardingUnitStepper.stepHeightCm(heightCm, -1, useImperial))
            },
            onIncrement = {
                onHeightCmChange(OnboardingUnitStepper.stepHeightCm(heightCm, +1, useImperial))
            },
            minusTag = "onboarding_height_minus",
            plusTag = "onboarding_height_plus",
            sliderTag = "onboarding_height_slider"
        )

        // Current Weight Slider & Stepper
        BiometricMetricCard(
            icon = Icons.Default.MonitorWeight,
            accent = colors.primary,
            title = "Current weight",
            valueText = UnitFormatters.formatWeight(weightKg, weightUnit, decimals = 1),
            badgeText = "BMI ${"%.1f".format(bmi)} · $bmiLabel",
            sliderValue = weightKg.toFloat(),
            valueRange = OnboardingUnitStepper.MIN_WEIGHT_KG.toFloat()..OnboardingUnitStepper.MAX_WEIGHT_KG.toFloat(),
            onSliderChange = {
                onWeightKgChange(OnboardingUnitStepper.snapWeightSliderKg(it.toDouble(), useImperial))
            },
            onDecrement = {
                onWeightKgChange(OnboardingUnitStepper.stepWeightKg(weightKg, -1, useImperial))
            },
            onIncrement = {
                onWeightKgChange(OnboardingUnitStepper.stepWeightKg(weightKg, +1, useImperial))
            },
            minusTag = "onboarding_weight_minus",
            plusTag = "onboarding_weight_plus",
            sliderTag = "onboarding_weight_slider"
        )

        // Target Weight Compact Stepper Card
        val deltaKg = goalWeightKg - weightKg
        val deltaDisplay = if (kotlin.math.abs(deltaKg) < 0.25) {
            "Maintain"
        } else {
            val sign = if (deltaKg > 0) "+" else "-"
            "$sign${UnitFormatters.formatWeight(kotlin.math.abs(deltaKg), weightUnit, decimals = 1)}"
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = colors.surfaceContainer,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(inks.hydrationInk.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Flag,
                            contentDescription = null,
                            tint = inks.hydrationInk,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Target weight",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = UnitFormatters.formatWeight(goalWeightKg, weightUnit, decimals = 1),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = TelemetryMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = colors.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = inks.hydrationInk.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = deltaDisplay,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = inks.hydrationInk,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            onGoalWeightKgChange(
                                OnboardingUnitStepper.stepWeightKg(
                                    currentKg = goalWeightKg,
                                    deltaSteps = -1,
                                    useImperial = useImperial,
                                    minKg = OnboardingUnitStepper.MIN_GOAL_WEIGHT_KG,
                                    maxKg = OnboardingUnitStepper.MAX_GOAL_WEIGHT_KG
                                )
                            )
                        },
                        modifier = Modifier.testTag("onboarding_goal_weight_minus")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = "Decrease target weight",
                            tint = colors.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            onGoalWeightKgChange(
                                OnboardingUnitStepper.stepWeightKg(
                                    currentKg = goalWeightKg,
                                    deltaSteps = +1,
                                    useImperial = useImperial,
                                    minKg = OnboardingUnitStepper.MIN_GOAL_WEIGHT_KG,
                                    maxKg = OnboardingUnitStepper.MAX_GOAL_WEIGHT_KG
                                )
                            )
                        },
                        modifier = Modifier.testTag("onboarding_goal_weight_plus")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Increase target weight",
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Weekly Activity Level
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Training & activity level",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.onBackground
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActivityLevel.entries.forEach { level ->
                    val selected = activityLevel == level
                    val shortTitle = when (level) {
                        ActivityLevel.SEDENTARY -> "Sedentary"
                        ActivityLevel.LIGHT -> "Light · 1-3d"
                        ActivityLevel.MODERATE -> "Moderate · 3-5d"
                        ActivityLevel.ACTIVE -> "Active · 6-7d"
                        ActivityLevel.ATHLETE -> "Athlete · 2x/d"
                    }
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectActivity(level) }
                            .testTag("onboarding_activity_${level.name.lowercase()}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) colors.primaryContainer else colors.surfaceContainer,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) colors.primary else colors.outlineVariant
                        )
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = shortTitle,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) colors.onPrimaryContainer else colors.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Live Calibrated Daily Blueprint Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("onboarding_live_blueprint_card"),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.ux_estimate),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.primary
                        )
                        Text(
                            text = "${liveTargets.targetCalories} kcal / day",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = TelemetryMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = colors.onSurface
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Text(
                            text = "TDEE ${liveTargets.tdeeKcal}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = TelemetryMonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MacroPreviewChip("Protein", "${liveTargets.proteinG}g", inks.proteinInk, Modifier.widthIn(min = 92.dp))
                    MacroPreviewChip("Carbs", "${liveTargets.carbsG}g", inks.carbsInk, Modifier.widthIn(min = 92.dp))
                    MacroPreviewChip("Fat", "${liveTargets.fatG}g", inks.fatInk, Modifier.widthIn(min = 92.dp))
                    MacroPreviewChip(
                        "Water",
                        UnitFormatters.formatWater(liveTargets.waterMl, waterUnit),
                        inks.hydrationInk,
                        Modifier.widthIn(min = 92.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun UnitPillSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) colors.primary else Color.Transparent
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) colors.onPrimary else colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BiometricSexCard(
    label: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = if (selected) colors.primaryContainer.copy(alpha = 0.45f) else colors.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) colors.primary else colors.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) colors.primary.copy(alpha = 0.16f) else colors.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Selected",
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun BiometricMetricCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    valueText: String,
    sliderValue: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onSliderChange: (Float) -> Unit,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    minusTag: String,
    plusTag: String,
    sliderTag: String,
    badgeText: String? = null
) {
    val colors = MaterialTheme.colorScheme
    val accentInk = app.rynpace.github.ui.theme.RynpaceTheme.colors.accessibleInkFor(accent)
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(accentInk.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentInk,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = valueText,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = TelemetryMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = colors.onSurface
                            )
                            if (badgeText != null) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = accentInk.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = accentInk,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onDecrement,
                        modifier = Modifier.testTag(minusTag)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = "Decrease $title",
                            tint = colors.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onIncrement,
                        modifier = Modifier.testTag(plusTag)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Increase $title",
                            tint = accentInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Slider(
                value = sliderValue.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = onSliderChange,
                valueRange = valueRange,
                colors = SliderDefaults.colors(
                    thumbColor = accentInk,
                    activeTrackColor = accentInk,
                    inactiveTrackColor = colors.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(sliderTag)
            )
        }
    }
}

@Composable
private fun MacroPreviewChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = TelemetryMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InlineAppearanceSelector(
    selectedThemeMode: ThemeMode,
    dynamicColorEnabled: Boolean,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("onboarding_theme_preview"),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val options = listOf(
                    Triple(ThemeMode.DARK, "Dark", Icons.Default.DarkMode),
                    Triple(ThemeMode.LIGHT, "Light", Icons.Default.LightMode),
                    Triple(ThemeMode.SYSTEM, "System", Icons.Default.BrightnessAuto)
                )
                options.forEach { (mode, label, icon) ->
                    val selected = selectedThemeMode == mode
                    val tag = when (mode) {
                        ThemeMode.DARK -> "onboarding_theme_dark"
                        ThemeMode.LIGHT -> "onboarding_theme_light"
                        ThemeMode.SYSTEM -> "onboarding_theme_system"
                    }
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectThemeMode(mode) }
                            .testTag(tag),
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) colors.primaryContainer else colors.surface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) colors.primary else colors.outlineVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) colors.primary else colors.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) colors.onPrimaryContainer else colors.onSurface
                            )
                        }
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = dynamicColorEnabled,
                            role = Role.Switch,
                            onValueChange = onToggleDynamicColor
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Wallpaper dynamic color",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = colors.onSurface
                        )
                        Text(
                            text = "Match your Android system palette",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = dynamicColorEnabled,
                        onCheckedChange = null
                    )
                }
            }
        }
    }
}

@Composable
internal fun ThemePreferencesStep(
    selectedThemeMode: ThemeMode,
    dynamicColorEnabled: Boolean,
    liveTargets: CalculatedNutritionTargets,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    val systemDark = isSystemInDarkTheme()
    val previewIsDark = when (selectedThemeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    val previewCanvas by animateColorAsState(
        targetValue = if (previewIsDark) DarkCanvas else AlabasterCanvas,
        animationSpec = tween(260),
        label = "preview_canvas"
    )
    val previewCard by animateColorAsState(
        targetValue = if (previewIsDark) DarkSurface else PureWhiteSurface,
        animationSpec = tween(260),
        label = "preview_card"
    )
    val previewBorder by animateColorAsState(
        targetValue = if (previewIsDark) DarkBorder else SlateBorder,
        animationSpec = tween(260),
        label = "preview_border"
    )
    val previewInk by animateColorAsState(
        targetValue = if (previewIsDark) HeroTextPrimary else MidnightInk,
        animationSpec = tween(260),
        label = "preview_ink"
    )
    val previewMuted by animateColorAsState(
        targetValue = if (previewIsDark) HeroTextSecondary else SlateSecondaryInk,
        animationSpec = tween(260),
        label = "preview_muted"
    )
    val previewAccent by animateColorAsState(
        targetValue = when {
            dynamicColorEnabled -> inks.hydrationInk
            previewIsDark -> PlasmaMagenta
            else -> PlasmaCrimsonLight
        },
        animationSpec = tween(260),
        label = "preview_accent"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (useScrollingWizard()) Modifier else Modifier.verticalScroll(rememberScrollState()))
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Appearance & theme",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.primary
            )
            Text(
                text = "Choose your visual theme",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onBackground
            )
            Text(
                text = "Preview how your dashboard adapts before entering. Change anytime in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("onboarding_theme_preview"),
            shape = RoundedCornerShape(24.dp),
            color = previewCanvas,
            border = BorderStroke(1.dp, previewBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Dashboard preview",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = previewAccent
                        )
                        Text(
                            text = "Today",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = previewInk
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = previewCard,
                        border = BorderStroke(1.dp, previewBorder)
                    ) {
                        Text(
                            text = if (previewIsDark) "Dark" else "Light",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = previewMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = previewCard,
                    border = BorderStroke(1.dp, previewBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Daily target",
                                style = MaterialTheme.typography.labelSmall,
                                color = previewMuted
                            )
                            Text(
                                text = "${liveTargets.targetCalories} kcal",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = TelemetryMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = previewInk
                            )
                        }
                        Text(
                            text = "${liveTargets.proteinG}g protein",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = previewAccent
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemeModeOptionCard(
                title = "Dark",
                subtitle = "High-contrast dark surfaces for gym and low-light sessions",
                icon = Icons.Default.DarkMode,
                swatchColors = listOf(DarkCanvas, PlasmaMagenta),
                selected = selectedThemeMode == ThemeMode.DARK,
                onClick = { onSelectThemeMode(ThemeMode.DARK) },
                modifier = Modifier.testTag("onboarding_theme_dark")
            )
            ThemeModeOptionCard(
                title = "Light",
                subtitle = "Crisp light surfaces with deep crimson contrast",
                icon = Icons.Default.LightMode,
                swatchColors = listOf(AlabasterCanvas, PlasmaCrimsonLight),
                selected = selectedThemeMode == ThemeMode.LIGHT,
                onClick = { onSelectThemeMode(ThemeMode.LIGHT) },
                modifier = Modifier.testTag("onboarding_theme_light")
            )
            ThemeModeOptionCard(
                title = "Follow System",
                subtitle = "Adapts automatically with your Android day and night schedule",
                icon = Icons.Default.BrightnessAuto,
                swatchColors = listOf(DarkCanvas, AlabasterCanvas),
                selected = selectedThemeMode == ThemeMode.SYSTEM,
                onClick = { onSelectThemeMode(ThemeMode.SYSTEM) },
                modifier = Modifier.testTag("onboarding_theme_system")
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = colors.surfaceContainer,
                border = BorderStroke(
                    width = if (dynamicColorEnabled) 1.5.dp else 1.dp,
                    color = if (dynamicColorEnabled) inks.hydrationInk else colors.outlineVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = dynamicColorEnabled,
                            role = Role.Switch,
                            onValueChange = onToggleDynamicColor
                        )
                        .testTag("onboarding_dynamic_color_switch")
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(inks.hydrationInk.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = inks.hydrationInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Material You Dynamic Color",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface
                        )
                        Text(
                            text = "Blend accent surfaces with your Android wallpaper palette",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = dynamicColorEnabled,
                        onCheckedChange = null
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ThemeModeOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    swatchColors: List<Color>,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) colors.primaryContainer.copy(alpha = 0.45f) else colors.surfaceContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) colors.primary else colors.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(swatchColors))
                    .padding(1.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(colors.surface.copy(alpha = 0.9f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) colors.primary else colors.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Selected",
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
