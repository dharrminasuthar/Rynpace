package app.rynpace.github.ui.wellness

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import app.rynpace.github.ui.components.tabularNums
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.R
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.ui.theme.*
import app.rynpace.github.ui.workout.isSystemReducedMotionEnabled
import java.text.NumberFormat
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun scheduledLift(raw: String, day: String): String? {
    if (raw.isBlank()) return null
    val parsedDay = runCatching { LocalDate.parse(day) }.getOrElse { LocalDate.now() }
    return app.rynpace.github.ui.workout.TrainingPlan.read(raw).slot(parsedDay).activeTitle.takeIf { it.isNotBlank() }
}

@Composable
private fun ReadinessDial(verdict: CompositeReadinessVerdict, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val contextLabels = androidx.compose.ui.platform.LocalResources.current
    val score = verdict.score?.takeIf { verdict.hasSufficientData }?.coerceIn(0, 100)
    val tier = if (score == null) stringResource(R.string.rp_check) else verdict.displayTier.resolve(contextLabels)
    val label = stringResource(R.string.rp_signal, score?.toString() ?: stringResource(R.string.rp_missing), tier)
    val reducedMotion = app.rynpace.github.ui.theme.RynpaceTheme.reducedMotion || isSystemReducedMotionEnabled(context)
    val progress = remember { Animatable(0f) }
    LaunchedEffect(score, reducedMotion) {
        val to = (score ?: 0) / 100f
        if (score == null || reducedMotion) progress.snapTo(to)
        else progress.animateTo(to, tween(245))
    }
    val pulse = colors.primary
    val tickInactive = colors.outline.copy(.6f)
    val trackBg = colors.onSurface.copy(.11f)
    Box(Modifier.fillMaxWidth().height(218.dp).clip(RoundedCornerShape(22.dp))
        .clickable(role = Role.Button, onClick = onOpen).testTag("today_dial")
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val r = size.minDimension * .413f
                val c = Offset(size.width / 2f, size.height / 2f)
                val arcBox = Size(r * 2f, r * 2f)
                val origin = Offset(c.x - r, c.y - r)
                val glowBrush = Brush.radialGradient(listOf(pulse.copy(.14f), Color.Transparent), c, r * 1.3f)
                val combinedWavePath = Path().apply {
                    for (side in floatArrayOf(-1f, 1f)) {
                        for (line in 0..16) {
                            val y = (line - 8) * r * .041f
                            moveTo(c.x + side * r * 1.12f, c.y + y * .22f)
                            cubicTo(
                                c.x + side * r * 1.44f, c.y + y - side * r * .46f,
                                c.x + side * r * 1.68f, c.y + 2f * y - side * r * .42f,
                                c.x + side * r * 2.6f, c.y + y + side * r * .45f
                            )
                        }
                    }
                }
                fun polar(degrees: Float, radius: Float): Offset {
                    val a = Math.toRadians(degrees.toDouble())
                    return Offset(c.x + cos(a).toFloat() * radius, c.y + sin(a).toFloat() * radius)
                }
                val tickStarts = Array(81) { index ->
                    val deg = 118f + 304f * index / 80f
                    polar(deg, r * 1.09f)
                }
                val tickEnds = Array(81) { index ->
                    val deg = 118f + 304f * index / 80f
                    polar(deg, r * if (index % 5 == 0) 1.17f else 1.13f)
                }
                val waveStroke = Stroke(.75.dp.toPx())
                val tickWidthPx = 1.dp.toPx()
                val trackStroke = Stroke(8.dp.toPx(), cap = StrokeCap.Round)
                val haloStroke = Stroke(16.dp.toPx(), cap = StrokeCap.Round)
                val knobOuter = 9.dp.toPx()
                val knobInner = 5.dp.toPx()
                val waveColor = pulse.copy(.35f)
                val haloColor = pulse.copy(.16f)

                onDrawBehind {
                    val filled = progress.value
                    drawCircle(glowBrush, r * 1.3f, c)
                    drawPath(combinedWavePath, waveColor, style = waveStroke)
                    for (index in 0..80) {
                        drawLine(
                            color = if (index / 80f <= filled) pulse else tickInactive,
                            start = tickStarts[index],
                            end = tickEnds[index],
                            strokeWidth = tickWidthPx
                        )
                    }
                    drawArc(trackBg, 118f, 304f, false, origin, arcBox, style = trackStroke)
                    if (filled > 0f) {
                        drawArc(haloColor, 118f, 304f * filled, false, origin, arcBox, style = haloStroke)
                        drawArc(pulse, 118f, 304f * filled, false, origin, arcBox, style = trackStroke)
                        val end = polar(118f + 304f * filled, r)
                        drawCircle(pulse, knobOuter, end)
                        drawCircle(Color.White, knobInner, end)
                    }
                }
            }
        )
        val animatedScore by androidx.compose.animation.core.animateIntAsState(
            targetValue = score ?: 0,
            animationSpec = if (score == null || reducedMotion) tween(0) else tween(260),
            label = "readiness_dial_score"
        )
        Column(Modifier.clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Bolt, null, tint = colors.primary)
            Text(
                text = if (score != null) animatedScore.toString() else "—",
                style = DashboardNumber.tabularNums().copy(fontSize = 56.sp, lineHeight = 62.sp)
            )
            Text(stringResource(R.string.rp_score), style = MaterialTheme.typography.labelMedium)
        }
        Text(tier, Modifier.align(Alignment.BottomCenter).clearAndSetSemantics {}, color = colors.primary,
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Metric(
    modifier: Modifier, icon: ImageVector, color: Color, label: String, value: String,
    ratio: Float? = null, note: String? = null, onOpen: (() -> Unit)? = null,
    numberTag: String? = null
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.clip(RoundedCornerShape(12.dp))
        .then(if (onOpen == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen))
        .semantics(mergeDescendants = true) {
            if (ratio != null) progressBarRangeInfo = ProgressBarRangeInfo(ratio.coerceIn(0f, 1f), 0f..1f)
        }.heightIn(min = 48.dp).padding(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(15.dp), tint = color)
            Spacer(Modifier.width(5.dp))
            Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        }
        Text(value, style = DashboardNumber.copy(fontSize = 19.sp, lineHeight = 24.sp),
            modifier = if (numberTag != null) Modifier.testTag(numberTag) else Modifier)
        if (ratio != null) {
            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp))
                .background(colors.onSurface.copy(.12f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(ratio.coerceIn(0f,1f)).background(color))
            }
        }
        if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

@Composable
internal fun TodayDashboard(
    state: WellnessUiState, summary: TodayCrossTabSummary, verdict: CompositeReadinessVerdict,
    prefs: UserPreferences, onFuel: () -> Unit, onLogMeal: () -> Unit,
    onWater: () -> Unit, onSettings: () -> Unit, onReadiness: () -> Unit, onRecovery: () -> Unit,
    activeDateKeys: Set<String> = emptySet(),
    todayDateKey: String = state.todayDateKey
) {
    val colors = MaterialTheme.colorScheme
    val inks = RynpaceTheme.colors
    val goals = summary.hasNutritionTargets
    val steps = state.todaySteps
    val missing = stringResource(R.string.rp_unknown)
    val formatter = NumberFormat.getIntegerInstance()
    fun ratio(amount: Int, target: Int) = if (goals && target > 0) amount.toFloat() / target else null

    val waterFormatted = UnitFormatters.formatWater(summary.waterMl, prefs.waterUnit)
    val waterGoalFormatted = UnitFormatters.formatWater(summary.waterTargetMl, prefs.waterUnit)
    val rings = remember(
        summary.consumedCalories,
        summary.calorieTarget,
        summary.consumedProteinG,
        summary.proteinTargetG,
        steps.steps,
        steps.goalSteps,
        summary.waterMl,
        summary.waterTargetMl,
        prefs.privacy.hideCalories,
        waterFormatted,
        waterGoalFormatted,
        inks.isDark
    ) {
        buildList {
            if (!prefs.privacy.hideCalories) {
                add(
                    app.rynpace.github.ui.components.ActivityRingSpec(
                        label = "Calories",
                        valueLabel = if (summary.calorieTarget > 0) "${summary.consumedCalories} / ${summary.calorieTarget}" else "${summary.consumedCalories} kcal",
                        progress = if (summary.calorieTarget > 0) summary.consumedCalories.toFloat() / summary.calorieTarget else 0f,
                        startColor = colors.primary,
                        endColor = inks.accentInk
                    )
                )
            }
            add(
                app.rynpace.github.ui.components.ActivityRingSpec(
                    label = "Protein",
                    valueLabel = if (summary.proteinTargetG > 0) "${summary.consumedProteinG}g / ${summary.proteinTargetG}g" else "${summary.consumedProteinG}g",
                    progress = if (summary.proteinTargetG > 0) summary.consumedProteinG.toFloat() / summary.proteinTargetG else 0f,
                    startColor = inks.proteinInk,
                    endColor = inks.proteinInk
                )
            )
            add(
                app.rynpace.github.ui.components.ActivityRingSpec(
                    label = "Steps",
                    valueLabel = "${formatter.format(steps.steps)} / ${formatter.format(steps.goalSteps)}",
                    progress = if (steps.goalSteps > 0) steps.steps.toFloat() / steps.goalSteps else 0f,
                    startColor = inks.carbsInk,
                    endColor = inks.carbsInk
                )
            )
            add(
                app.rynpace.github.ui.components.ActivityRingSpec(
                    label = "Water",
                    valueLabel = if (summary.waterTargetMl > 0) "$waterFormatted / $waterGoalFormatted" else waterFormatted,
                    progress = if (summary.waterTargetMl > 0) summary.waterMl.toFloat() / summary.waterTargetMl else 0f,
                    startColor = inks.hydrationInk,
                    endColor = inks.hydrationInk
                )
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth().testTag("today_essentials_card")) {
        val scale = LocalDensity.current.fontScale
        val compact = maxWidth < 300.dp || scale > 1.2f
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(R.string.today_rings_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    if (scale <= 1.35f) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(modifier = Modifier.clickable(onClick = onFuel)) {
                                app.rynpace.github.ui.components.NestedActivityRings(
                                    rings = rings,
                                    size = 104.dp,
                                    strokeWidth = 8.dp,
                                    gap = 3.5.dp
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rings.forEach { ring ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(8.dp)
                                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                                    .background(ring.startColor)
                                            )
                                            Text(
                                                text = ring.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = ring.valueLabel,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.onSurface,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Calorie status tile (preserves privacy & incomplete-day semantics)
                    if (prefs.privacy.hideCalories) {
                        TextButton(onFuel, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("today_calories_private")) {
                            Text(stringResource(R.string.feature_choice_calories) + " · " + stringResource(R.string.profile_hidden))
                        }
                    } else if (summary.missingEnergy) {
                        TextButton(onFuel, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("today_summary_calories_tile")) {
                            Text(
                                if (summary.hasMeasuredEnergy) stringResource(R.string.ux_measured, summary.consumedCalories)
                                else stringResource(R.string.ux_missing)
                            )
                        }
                    } else {
                        val fraction = ratio(summary.consumedCalories, summary.calorieTarget)
                        val goalState = fraction?.let {
                            stringResource(R.string.tracking_daily_percent, (it * 100).roundToInt().toString())
                        } ?: stringResource(R.string.tracking_no_target)
                        Metric(
                            Modifier.fillMaxWidth().testTag("today_summary_calories_tile").semantics { stateDescription = goalState },
                            Icons.Default.LocalFireDepartment,
                            inks.carbsInk,
                            stringResource(R.string.feature_choice_calories),
                            stringResource(R.string.rp_kcal, summary.consumedCalories),
                            fraction,
                            if (goals) stringResource(R.string.rp_food_left, (summary.calorieTarget - summary.consumedCalories).coerceAtLeast(0)) else null,
                            onFuel,
                            "today_remaining_calories_text"
                        )
                    }

                    // Macro distribution strip (Protein, Carbs, Fat)
                    val nutrients = listOf(
                        Triple(R.string.tracking_protein, summary.consumedProteinG.takeUnless { summary.missingProtein }, summary.proteinTargetG),
                        Triple(R.string.tracking_carbs, summary.carbsG, summary.carbsTargetG),
                        Triple(R.string.tracking_fat, summary.fatG, summary.fatTargetG)
                    )
                    val accents = listOf(inks.proteinInk, inks.carbsInk, inks.fatInk)
                    @Composable fun nutrient(index: Int, width: Modifier) {
                        val (label, grams, target) = nutrients[index]
                        val fraction = grams?.let { ratio(it, target) }
                        Column(width, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(label), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                            Text(
                                grams?.let { stringResource(R.string.rynpace_grams, it) } ?: missing,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                            if (fraction != null) {
                                LinearProgressIndicator(
                                    progress = { fraction.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                                    color = accents[index],
                                    trackColor = colors.onSurface.copy(alpha = 0.12f),
                                    drawStopIndicator = {}
                                )
                            }
                        }
                    }
                    if (scale > 1.5f) {
                        nutrients.indices.forEach { nutrient(it, Modifier.fillMaxWidth()) }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            nutrients.indices.forEach { nutrient(it, Modifier.weight(1f)) }
                        }
                    }

                    // 1-tap Log Meal + Quick Water actions
                    val waterButtonText = if (prefs.lastWaterMl > 0) {
                        "+ " + UnitFormatters.formatWater(prefs.lastWaterMl, prefs.waterUnit)
                    } else {
                        stringResource(if (prefs.waterUnit == WaterUnit.OZ) R.string.tracking_quick_oz else R.string.tracking_quick_ml)
                    }
                    if (scale > 1.35f) {
                        FilledTonalButton(
                            onLogMeal,
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("today_quick_log_meal_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(stringResource(R.string.ux_meal_add))
                        }
                        FilledTonalButton(
                            onWater,
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("today_quick_add_water_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(waterButtonText)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onLogMeal,
                                Modifier.weight(1f).heightIn(min = 48.dp).testTag("today_quick_log_meal_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(stringResource(R.string.ux_meal_add), maxLines = 1)
                            }
                            FilledTonalButton(
                                onWater,
                                Modifier.weight(1f).heightIn(min = 48.dp).testTag("today_quick_add_water_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(waterButtonText, maxLines = 1)
                            }
                        }
                    }

                    if (!goals) {
                        TextButton(onSettings, Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("today_set_targets")) {
                            Text(stringResource(R.string.rp_setup))
                        }
                    }

                    if (!compact && verdict.score != null) {
                        ReadinessDial(verdict, onReadiness)
                    } else if (compact && verdict.score != null) {
                        TextButton(
                            onClick = onReadiness,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("today_dial")
                        ) {
                            Text(
                                stringResource(
                                    R.string.rp_signal,
                                    verdict.score.toString(),
                                    verdict.displayTier.resolve(androidx.compose.ui.platform.LocalResources.current)
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
