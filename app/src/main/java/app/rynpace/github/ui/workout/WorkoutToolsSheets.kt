package app.rynpace.github.ui.workout

import app.rynpace.github.ui.ScrollableFormDialog
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.MuscleRecoveryStatus
import kotlin.math.roundToInt
import app.rynpace.github.data.RoutineExerciseSpec
import app.rynpace.github.data.preferences.DistanceUnit
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.ProteinEmerald
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun MuscleRecoveryHeatmapCard(
    statuses: List<MuscleRecoveryStatus>,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(
                    text = "Recent training load",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Logged sets over 72 hours. This estimate cannot measure fatigue, injury or readiness.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                statuses.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { item ->
                            val statusColor = when {
                                item.recoveryPercent >= 80 -> ProteinEmerald
                                item.recoveryPercent >= 50 -> CarbsAmber
                                else -> FatRose
                            }
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                color = statusColor.copy(alpha = 0.11f),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.muscleGroup,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (item.recentSetsCount == 0) "—" else "${item.recentSetsCount}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = statusColor
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { (100 - item.recoveryPercent) / 100f },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(3.dp)),
                                        color = statusColor,
                                        trackColor = MaterialTheme.colorScheme.surface
                                    )
                                    Text(
                                        text = if (item.recentSetsCount > 0) "sets logged" else "No sets",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Pure unit-aware plate calculator math used by [BarbellPlateCalculatorDialog] (#97).
 */
object BarbellPlateCalculatorMath {
    // Keep the rendered plate list bounded even during pasted, partially edited input.
    const val MAX_TARGET = 5000.0
    val KG_PLATES = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
    val LB_PLATES = listOf(45.0, 35.0, 25.0, 10.0, 5.0, 2.5)

    fun initialTargetDisplay(initialWeightKg: Double, weightUnit: WeightUnit): Double {
        val converted = UnitFormatters.kgToDisplay(initialWeightKg.coerceAtLeast(0.0), weightUnit)
        return (converted * 10.0).roundToInt() / 10.0
    }

    fun defaultBarDisplay(defaultBarWeightKg: Double, weightUnit: WeightUnit): Double {
        if (weightUnit == WeightUnit.KG) return defaultBarWeightKg
        return when {
            defaultBarWeightKg <= 12.0 -> 25.0
            defaultBarWeightKg <= 17.5 -> 35.0
            defaultBarWeightKg <= 22.5 -> 45.0
            else -> (UnitFormatters.kgToDisplay(defaultBarWeightKg, WeightUnit.LB) * 2.0).roundToInt() / 2.0
        }
    }

    fun calculatePlatesPerSide(
        targetDisplay: Double,
        barWeightDisplay: Double,
        weightUnit: WeightUnit
    ): Pair<List<Double>, Double> {
        val availablePlates = if (weightUnit == WeightUnit.LB) LB_PLATES else KG_PLATES
        if (!barWeightDisplay.isFinite() || barWeightDisplay !in 0.0..MAX_TARGET ||
            !targetDisplay.isFinite() || targetDisplay > MAX_TARGET
        ) return emptyList<Double>() to barWeightDisplay
        val safeTarget = targetDisplay.coerceAtLeast(barWeightDisplay)
        var rem = (safeTarget - barWeightDisplay) / 2.0
        val out = mutableListOf<Double>()
        for (p in availablePlates) {
            while (rem + 0.001 >= p) {
                out.add(p)
                rem -= p
            }
        }
        return out to (barWeightDisplay + out.sum() * 2.0)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun BarbellPlateCalculatorDialog(
    weightUnit: WeightUnit = WeightUnit.KG,
    defaultBarWeightKg: Double = 20.0,
    initialWeightKg: Double = 80.0,
    onDismiss: () -> Unit
) {
    val isLb = weightUnit == WeightUnit.LB
    val initialDisplay = remember(initialWeightKg, weightUnit) {
        BarbellPlateCalculatorMath.initialTargetDisplay(initialWeightKg, weightUnit)
    }
    var targetInput by remember(initialWeightKg, weightUnit) {
        mutableStateOf(formatCompact(initialDisplay))
    }
    var barWeightDisplay by remember(defaultBarWeightKg, weightUnit) {
        androidx.compose.runtime.mutableDoubleStateOf(BarbellPlateCalculatorMath.defaultBarDisplay(defaultBarWeightKg, weightUnit))
    }

    val parsed = targetInput.trim().replace(",", ".").toDoubleOrNull()
    val invalidTarget = parsed == null || parsed !in barWeightDisplay..BarbellPlateCalculatorMath.MAX_TARGET
    val targetDisplay = if (invalidTarget) barWeightDisplay else checkNotNull(parsed)

    val (platesPerSide, achievableTotal) = remember(targetDisplay, barWeightDisplay, weightUnit) {
        BarbellPlateCalculatorMath.calculatePlatesPerSide(targetDisplay, barWeightDisplay, weightUnit)
    }

    val unitLbl = weightUnit.label

    ScrollableFormDialog(
        onDismissRequest = onDismiss,
        dismissButton = {},
        title = { Text("Barbell Plate Calculator ($unitLbl)") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val barOptions = if (isLb) {
                    listOf(45.0 to "45 lb Bar", 35.0 to "35 lb Bar", 25.0 to "25 lb EZ")
                } else {
                    listOf(20.0 to "20 kg Bar", 15.0 to "15 kg Bar", 10.0 to "10 kg EZ")
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    barOptions.forEach { (w, label) ->
                        FilterChip(
                            selected = barWeightDisplay == w,
                            onClick = { barWeightDisplay = w },
                            label = { Text(label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = targetInput,
                    isError = invalidTarget,
                    supportingText = if (invalidTarget) {
                        { Text("Enter ${formatCompact(barWeightDisplay)} to ${formatCompact(BarbellPlateCalculatorMath.MAX_TARGET)} $unitLbl") }
                    } else null,
                    onValueChange = { targetInput = it },
                    label = { Text("Target Total Weight ($unitLbl)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("plate_calc_weight_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                val stepDeltas = if (isLb) listOf(-10.0, -5.0, 5.0, 10.0) else listOf(-5.0, -2.5, 2.5, 5.0)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    stepDeltas.forEach { delta ->
                        FilledTonalButton(
                            onClick = {
                                val next = (targetDisplay + delta).coerceIn(barWeightDisplay, BarbellPlateCalculatorMath.MAX_TARGET)
                                targetInput = formatCompact(next)
                            },
                            modifier = Modifier
                                .widthIn(min = 54.dp)
                                .heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                if (delta > 0) "+${formatCompact(delta)}" else formatCompact(delta),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                if (!invalidTarget) Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            modifier = Modifier.testTag("plate_each_side_summary"),
                            text = "Load Per Side • Total ${formatCompact(achievableTotal)} $unitLbl",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("plate_stack_scroll_row").horizontalScroll(rememberScrollState()).heightIn(min = 74.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(26.dp)
                                    .height(10.dp)
                                    .background(Color(0xFF64748B), RoundedCornerShape(3.dp))
                            )
                            if (platesPerSide.isEmpty()) {
                                Text(
                                    text = "Empty bar only",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                )
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    platesPerSide.forEachIndexed { index, plate ->
                                        val (color, heightDp) = plateVisualSpec(plate, isLb)
                                        Box(
                                            modifier = Modifier
                                                .testTag("plate_$index").widthIn(min = 30.dp)
                                                .heightIn(min = heightDp.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(color).padding(horizontal = 4.dp, vertical = 2.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = formatCompact(plate),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = plateLabelContrastColor(color)
                                            )
                                        }
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .width(18.dp)
                                    .height(10.dp)
                                    .background(Color(0xFF94A3B8), RoundedCornerShape(3.dp))
                            )
                        }

                        if (platesPerSide.isNotEmpty()) {
                            if (platesPerSide.size >= 6) {
                                Text("Scroll to inspect each plate", Modifier.testTag("plate_scroll_hint"),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            val grouped = platesPerSide
                                .groupingBy { it }
                                .eachCount()
                                .entries
                                .joinToString(" + ") { (plate, count) -> "$count × ${formatCompact(plate)} $unitLbl" }
                            Text(
                                text = "Each side: $grouped",
                                modifier = Modifier.testTag("plate_breakdown_legend"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        }
    )
}

private fun plateVisualSpec(value: Double, isLb: Boolean): Pair<Color, Int> = if (isLb) {
    when (value) {
        45.0 -> Color(0xFF1D63FF) to 68
        35.0 -> Color(0xFFFACC15) to 60
        25.0 -> Color(0xFF16A34A) to 54
        10.0 -> Color(0xFF334155) to 46
        5.0 -> Color(0xFFE2E8F0) to 40
        else -> Color(0xFFCBD5E1) to 34
    }
} else {
    when (value) {
        25.0 -> Color(0xFFDC2626) to 68
        20.0 -> Color(0xFF1D63FF) to 64
        15.0 -> Color(0xFFFACC15) to 58
        10.0 -> Color(0xFF16A34A) to 52
        5.0 -> Color(0xFFE2E8F0) to 44
        2.5 -> Color(0xFF334155) to 38
        else -> Color(0xFFCBD5E1) to 32
    }
}

@Composable
fun IntervalTimerCard(
    state: IntervalTimerState,
    onSelectPreset: (label: String, workSec: Int, restSec: Int, totalRounds: Int) -> Unit,
    onToggleStartPause: () -> Unit,
    onReset: () -> Unit,
    onSaveSession: () -> Unit
) {
    val modeLabel = state.modeLabel
    val workSec = state.workSec
    val restSec = state.restSec
    val totalRounds = state.totalRounds
    val isRunning = state.isRunning
    val isWorkPhase = state.isWorkPhase
    val currentRound = state.currentRound
    val secondsRemaining = state.secondsRemaining
    val elapsedTotalSeconds = state.elapsedTotalSeconds
    val isFinished = state.isFinished

    val phaseDuration = (if (isWorkPhase) workSec else restSec).coerceAtLeast(1)
    val phaseProgress = (secondsRemaining.toFloat() / phaseDuration.toFloat()).coerceIn(0f, 1f)
    val phaseColor = when {
        isFinished -> ProteinEmerald
        isWorkPhase -> MaterialTheme.colorScheme.primary
        else -> CarbsAmber
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("HIIT, Tabata & EMOM Timer", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Built-in interval timer with alerts on completion",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val presets = listOf(
                    Triple("Tabata 20/10", 20 to 10, 8),
                    Triple("HIIT 40/20", 40 to 20, 10),
                    Triple("EMOM 60s", 60 to 0, 10),
                    Triple("AMRAP 12m", 720 to 0, 1)
                )
                items(presets) { (label, times, rounds) ->
                    FilterChip(
                        selected = modeLabel == label.substringBefore(" "),
                        onClick = { onSelectPreset(label.substringBefore(" "), times.first, times.second, rounds) },
                        label = { Text(label) }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.size(168.dp), contentAlignment = Alignment.Center) {
                    val trackColor = MaterialTheme.colorScheme.surfaceVariant
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 12.dp.toPx()
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = phaseColor,
                            startAngle = -90f,
                            sweepAngle = 360f * phaseProgress,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when {
                                isFinished -> "DONE"
                                isWorkPhase -> "WORK"
                                else -> "REST"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = phaseColor
                        )
                        val mins = secondsRemaining / 60
                        val secs = secondsRemaining % 60
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", mins, secs),
                            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Round $currentRound / $totalRounds",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onToggleStartPause,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("hiit_start_pause_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            isFinished -> "Restart"
                            isRunning -> "Pause"
                            elapsedTotalSeconds > 0 -> "Resume"
                            else -> "Start Timer"
                        }
                    )
                }
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier.height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reset timer")
                }
            }

            if (elapsedTotalSeconds >= 10 || isFinished) {
                val minsLogged = ((elapsedTotalSeconds + 59) / 60).coerceAtLeast(1)
                val estKcal = CoreMetricDomain.estimateCardioCalories("HIIT", minsLogged)
                FilledTonalButton(
                    onClick = onSaveSession,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("save_hiit_session_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Log $modeLabel Session ($minsLogged min • ~$estKcal kcal)")
                }
            }
        }
    }
}

@Composable
fun LogCardioDialog(
    distanceUnit: DistanceUnit = DistanceUnit.KM,
    onDismiss: () -> Unit,
    onSave: (activityType: String, durationMin: Int, distanceKm: Double, kcal: Int?, hrBpm: Int?, notes: String) -> Unit
) {
    var activity by remember { mutableStateOf("Running") }
    var duration by remember { mutableStateOf("30") }
    var distanceInput by remember { mutableStateOf(if (distanceUnit == DistanceUnit.KM) "5.0" else "3.1") }
    var avgHr by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    val durVal = duration.toIntOrNull() ?: 0
    val distDisplay = distanceInput.replace(",", ".").toDoubleOrNull() ?: 0.0
    val distKm = UnitFormatters.displayToKm(distDisplay, distanceUnit)
    val paceText = if (durVal > 0 && distDisplay > 0.1) {
        val paceMinPerUnit = durVal.toDouble() / distDisplay
        val wholeMin = paceMinPerUnit.toInt()
        val sec = ((paceMinPerUnit - wholeMin) * 60).toInt()
        String.format(Locale.US, "%d:%02d min/%s", wholeMin, sec, distanceUnit.label)
    } else "—"
    val estBurn = CoreMetricDomain.estimateCardioCalories(activity, durVal.coerceAtLeast(1), distKm)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Cardio Session") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(CoreMetricDomain.cardioActivityTypes) { type ->
                        FilterChip(
                            selected = activity == type,
                            onClick = { activity = type },
                            label = { Text(type) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = duration,
                        onValueChange = { duration = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Duration (min)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = distanceInput,
                        onValueChange = { distanceInput = it },
                        label = { Text("Distance (${distanceUnit.label})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = avgHr,
                    onValueChange = { avgHr = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Avg Heart Rate (bpm, optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Pace: $paceText", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("Est. $estBurn kcal", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(activity, durVal.coerceAtLeast(1), distKm, estBurn, avgHr.toIntOrNull(), notes)
                },
                enabled = durVal > 0
            ) {
                Text("Log Cardio")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun RoutineCardItem(
    name: String,
    splitTag: String,
    exercises: List<RoutineExerciseSpec>,
    onStart: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Text(
                        text = "$splitTag • ${exercises.size} exercises",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete routine", modifier = Modifier.size(18.dp))
                    }
                }
                Button(
                    onClick = onStart,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Start")
                }
            }
            Text(
                text = exercises.joinToString(" • ") { "${it.name} (${it.targetSets}×)" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatCompact(v: Double): String {
    return if (v % 1.0 == 0.0) v.toInt().toString()
    else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
}


// Pick the higher-contrast foreground for small numeric labels, including red plates.
internal fun plateLabelContrastColor(background: Color): Color =
    if (background.luminance() > 0.179f) Color.Black else Color.White
