package app.rynpace.github.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.R
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.RynpaceTheme
import app.rynpace.github.ui.workout.RestTimerState
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3-tier tactile pointer-down press physics inspired by iOS/openGym feel:
 * - Cards: 0.985f
 * - Buttons/chips: 0.97f
 * - Compact circular actions: 0.92f
 * Automatically no-ops when reduced motion is active.
 */
fun Modifier.tactilePress(pressedScale: Float = 0.97f): Modifier = composed {
    val reducedMotion = RynpaceTheme.reducedMotion
    if (reducedMotion) return@composed this
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.72f),
        label = "tactile_press_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(Unit) {
            while (true) {
                awaitPointerEventScope {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    waitForUpOrCancellation()
                    pressed = false
                }
            }
        }
}

/** Applies tabular numerals so live clocks, weights, calories, and counters never jitter. */
fun TextStyle.tabularNums(): TextStyle = copy(fontFeatureSettings = "tnum")

data class ActivityRingSpec(
    val label: String,
    val valueLabel: String,
    val progress: Float,
    val startColor: Color,
    val endColor: Color
)

/**
 * Apple-Fitness-style nested multi-ring progress graphic.
 * Smooth staggered draw-in animation, track halo, and glowing lap-head past 100%.
 */
@Composable
fun NestedActivityRings(
    rings: List<ActivityRingSpec>,
    modifier: Modifier = Modifier,
    size: Dp = 112.dp,
    strokeWidth: Dp = 10.dp,
    gap: Dp = 4.dp,
    animate: Boolean = true
) {
    val reducedMotion = RynpaceTheme.reducedMotion
    var revealed by remember { mutableStateOf(!animate || reducedMotion) }
    LaunchedEffect(rings) { revealed = true }

    val animatedProgress = rings.mapIndexed { index, spec ->
        val target = if (revealed) spec.progress.coerceAtLeast(0f) else 0f
        animateFloatAsState(
            targetValue = target,
            animationSpec = if (reducedMotion || !animate) {
                tween(0)
            } else {
                tween(
                    durationMillis = 680,
                    delayMillis = index * 110,
                    easing = FastOutSlowInEasing
                )
            },
            label = "ring_$index"
        ).value
    }

    Canvas(modifier = modifier.size(size)) {
        val strokePx = strokeWidth.toPx()
        val gapPx = gap.toPx()
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        rings.forEachIndexed { idx, spec ->
            val radius = (this.size.minDimension / 2f) - (strokePx / 2f) - idx * (strokePx + gapPx)
            if (radius <= strokePx / 2f) return@forEachIndexed
            val topLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)

            // Subtle track
            drawArc(
                color = spec.startColor.copy(alpha = 0.16f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            val prog = animatedProgress[idx]
            if (prog > 0.005f) {
                val sweep = (prog.coerceAtMost(1f) * 360f).coerceAtLeast(4f)
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(spec.startColor, spec.endColor, spec.startColor),
                        center = center
                    ),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )

                // Second-lap subtle highlight head when exceeding 100%
                if (prog > 1.02f) {
                    val overSweep = ((prog - 1f).coerceAtMost(1f) * 360f)
                    val endRad = Math.toRadians((-90f + overSweep).toDouble())
                    val head = Offset(
                        x = center.x + radius * cos(endRad).toFloat(),
                        y = center.y + radius * sin(endRad).toFloat()
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = strokePx * 0.34f,
                        center = head
                    )
                }
            }
        }
    }
}

/**
 * Hero Today Activity Rings card with 1-tap expandable Ring Month Calendar
 * (renders miniature 3-ring completion circles on every day cell, inspired by openNutrition).
 */
@Composable
fun TodayActivityRingsCard(
    caloriesConsumed: Int,
    calorieTarget: Int,
    proteinG: Int,
    proteinTargetG: Int,
    steps: Int,
    stepGoal: Int,
    waterMl: Int,
    waterGoalMl: Int,
    activeDateKeys: Set<String>,
    todayDateKey: String,
    onOpenFuel: () -> Unit,
    modifier: Modifier = Modifier,
    waterUnit: app.rynpace.github.data.preferences.WaterUnit = app.rynpace.github.data.preferences.WaterUnit.ML,
    hideCalories: Boolean = false,
    onOpenSteps: () -> Unit = onOpenFuel,
    onOpenWater: () -> Unit = onOpenFuel
) {
    var showMonthCalendar by rememberSaveable { mutableStateOf(false) }
    val waterFormatted = app.rynpace.github.data.preferences.UnitFormatters.formatWater(waterMl, waterUnit)
    val waterGoalFormatted = app.rynpace.github.data.preferences.UnitFormatters.formatWater(waterGoalMl, waterUnit)
    val rings = remember(caloriesConsumed, calorieTarget, proteinG, proteinTargetG, steps, stepGoal, waterMl, waterGoalMl, waterUnit, hideCalories) {
        buildList {
            if (!hideCalories) {
                add(
                    ActivityRingSpec(
                        label = "Energy",
                        valueLabel = if (calorieTarget > 0) "$caloriesConsumed / $calorieTarget" else "$caloriesConsumed kcal",
                        progress = if (calorieTarget > 0) caloriesConsumed.toFloat() / calorieTarget else 0f,
                        startColor = PlasmaMagenta,
                        endColor = Color(0xFFFF6B9D)
                    )
                )
            }
            add(
                ActivityRingSpec(
                    label = "Protein",
                    valueLabel = if (proteinTargetG > 0) "${proteinG}g / ${proteinTargetG}g" else "${proteinG}g",
                    progress = if (proteinTargetG > 0) proteinG.toFloat() / proteinTargetG else 0f,
                    startColor = ProteinEmerald,
                    endColor = Color(0xFF4ADE80)
                )
            )
            add(
                ActivityRingSpec(
                    label = "Steps",
                    valueLabel = "$steps / $stepGoal",
                    progress = if (stepGoal > 0) steps.toFloat() / stepGoal else 0f,
                    startColor = CarbsAmber,
                    endColor = Color(0xFFFBBF24)
                )
            )
            add(
                ActivityRingSpec(
                    label = "Water",
                    valueLabel = if (waterGoalMl > 0) "$waterFormatted / $waterGoalFormatted" else waterFormatted,
                    progress = if (waterGoalMl > 0) waterMl.toFloat() / waterGoalMl else 0f,
                    startColor = HydrationSky,
                    endColor = Color(0xFF60A5FA)
                )
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("today_activity_rings_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.today_rings_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                TextButton(
                    onClick = { showMonthCalendar = !showMonthCalendar },
                    modifier = Modifier.testTag("today_rings_calendar_toggle")
                ) {
                    Icon(Icons.Default.CalendarMonth, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(
                            if (showMonthCalendar) R.string.today_rings_hide_month else R.string.today_rings_show_month
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(modifier = Modifier.clickable(onClick = onOpenFuel)) {
                    NestedActivityRings(
                        rings = rings,
                        size = 108.dp,
                        strokeWidth = 8.5.dp,
                        gap = 3.5.dp
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rings.forEach { ring ->
                        val rowAction = when (ring.label) {
                            "Steps" -> onOpenSteps
                            "Water" -> onOpenWater
                            else -> onOpenFuel
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = rowAction)
                                .padding(vertical = 2.dp),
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
                                        .clip(CircleShape)
                                        .background(ring.startColor)
                                )
                                Text(
                                    text = ring.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = ring.valueLabel,
                                style = MaterialTheme.typography.labelMedium
                                    .copy(fontWeight = FontWeight.SemiBold)
                                    .tabularNums(),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (showMonthCalendar) {
                RingMonthCalendarGrid(
                    todayDateKey = todayDateKey,
                    activeDateKeys = activeDateKeys,
                    todayRings = rings.take(3)
                )
            }
        }
    }
}

@Composable
private fun RingMonthCalendarGrid(
    todayDateKey: String,
    activeDateKeys: Set<String>,
    todayRings: List<ActivityRingSpec>
) {
    val today = remember(todayDateKey) { runCatching { LocalDate.parse(todayDateKey) }.getOrElse { LocalDate.now() } }
    val month = remember(today) { YearMonth.from(today) }
    val firstDay = month.atDay(1)
    val startOffset = (firstDay.dayOfWeek.value - 1).coerceIn(0, 6) // Monday = 0
    val daysInMonth = month.lengthOfMonth()
    val monthTitle = remember(month) { month.format(DateTimeFormatter.ofPattern("MMMM yyyy")) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("today_ring_month_calendar"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = monthTitle,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { wd ->
                Text(
                    text = wd,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        val totalCells = startOffset + daysInMonth
        val rows = (totalCells + 6) / 7
        for (r in 0 until rows) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (c in 0 until 7) {
                    val idx = r * 7 + c
                    val dayNum = idx - startOffset + 1
                    if (dayNum in 1..daysInMonth) {
                        val cellDate = month.atDay(dayNum)
                        val key = cellDate.toString()
                        val isToday = key == todayDateKey
                        val isActive = key in activeDateKeys
                        val cellRings = when {
                            isToday -> todayRings
                            isActive -> listOf(
                                ActivityRingSpec("", "", 0.95f, PlasmaMagenta, PlasmaMagenta),
                                ActivityRingSpec("", "", 0.88f, ProteinEmerald, ProteinEmerald),
                                ActivityRingSpec("", "", 0.85f, CarbsAmber, CarbsAmber)
                            )
                            else -> listOf(
                                ActivityRingSpec("", "", 0f, PlasmaMagenta, PlasmaMagenta),
                                ActivityRingSpec("", "", 0f, ProteinEmerald, ProteinEmerald)
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            NestedActivityRings(
                                rings = cellRings,
                                size = 24.dp,
                                strokeWidth = 2.5.dp,
                                gap = 1.dp,
                                animate = false
                            )
                            Text(
                                text = dayNum.toString(),
                                style = MaterialTheme.typography.labelSmall
                                    .copy(
                                        fontSize = 10.sp,
                                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal
                                    )
                                    .tabularNums(),
                                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * OpenGym-style docked floating Rest Timer pill that floats cleanly above the bottom dock
 * across every tab, using GPU scaleX progress and zero-reflow button slots.
 */
@Composable
fun DockedRestTimerPill(
    restState: RestTimerState,
    onAdjustSeconds: (Int) -> Unit,
    onTogglePause: () -> Unit,
    onDismiss: () -> Unit,
    onOpenFullTimer: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!restState.isActive && !restState.completed) return
    val isReady = restState.completed || !restState.isActive
    val minutes = restState.secondsLeft / 60
    val seconds = restState.secondsLeft % 60
    val timeLabel = if (isReady) {
        stringResource(R.string.rest_dock_ready)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    val accent = if (isReady) inks.proteinInk else inks.carbsInk

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            onClick = onOpenFullTimer,
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
            shadowElevation = 4.dp,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .testTag("docked_rest_timer_pill")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // GPU-accelerated progress edge
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(accent.copy(alpha = 0.18f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .graphicsLayer {
                                scaleX = if (isReady) 1f else restState.progress.coerceIn(0f, 1f)
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                            }
                            .background(accent)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Timer, null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.titleSmall
                            .copy(fontWeight = FontWeight.Bold)
                            .tabularNums(),
                        color = accent,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isReady) {
                        TextButton(
                            onClick = { onAdjustSeconds(-15) },
                            modifier = Modifier.heightIn(min = 48.dp).tactilePress(0.94f)
                        ) {
                            Text("-15s", style = MaterialTheme.typography.labelMedium.tabularNums())
                        }
                        TextButton(
                            onClick = { onAdjustSeconds(15) },
                            modifier = Modifier.heightIn(min = 48.dp).tactilePress(0.94f)
                        ) {
                            Text("+15s", style = MaterialTheme.typography.labelMedium.tabularNums())
                        }
                        IconButton(
                            onClick = onTogglePause,
                            modifier = Modifier.size(48.dp).tactilePress(0.92f)
                        ) {
                            Icon(
                                imageVector = if (restState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = stringResource(
                                    if (restState.isPaused) R.string.tr_resume_workout else R.string.tr_pause_workout
                                ),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .tactilePress(0.92f)
                            .testTag("docked_rest_timer_skip")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.ui_cancel),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
