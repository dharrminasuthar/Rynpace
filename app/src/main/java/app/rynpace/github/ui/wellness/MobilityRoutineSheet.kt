package app.rynpace.github.ui.wellness

import androidx.compose.ui.semantics.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.MobilityRoutine
import app.rynpace.github.ui.theme.ProteinEmerald
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun MobilityRoutinePlayerSheet(
    routine: MobilityRoutine,
    onCompleted: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var stepIndex by remember(routine.id) { mutableIntStateOf(0) }
    var secondsLeft by remember(routine.id) { mutableIntStateOf(routine.steps.first().durationSeconds) }
    var isPlaying by remember(routine.id) { mutableStateOf(false) }
    var isFinished by remember(routine.id) { mutableStateOf(false) }
    var recorded by remember(routine.id) { mutableStateOf(false) }

    val currentStep = routine.steps[stepIndex.coerceIn(0, routine.steps.lastIndex)]
    val progress = (secondsLeft.toFloat() / currentStep.durationSeconds.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    fun advanceOrFinish() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (stepIndex < routine.steps.lastIndex) {
            stepIndex += 1
            secondsLeft = routine.steps[stepIndex].durationSeconds
        } else {
            isPlaying = false
            isFinished = true
            secondsLeft = 0
        }
    }

    LaunchedEffect(isPlaying, secondsLeft, stepIndex) {
        if (!isPlaying || isFinished) return@LaunchedEffect
        delay(1000L)
        if (secondsLeft > 1) {
            secondsLeft -= 1
        } else {
            advanceOrFinish()
        }
    }

    val proteinInk = app.rynpace.github.ui.theme.RynpaceTheme.colors.proteinInk
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = routine.title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "${routine.focusTag} • Step ${stepIndex + 1} of ${routine.steps.size}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )

        Box(modifier = Modifier.size(176.dp), contentAlignment = Alignment.Center) {
            val trackColor = MaterialTheme.colorScheme.surfaceVariant
            val ringColor = if (isFinished) proteinInk else MaterialTheme.colorScheme.primary
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 13.dp.toPx()
                val inset = stroke / 2f
                val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * (if (isFinished) 1f else progress),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (isFinished) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Routine complete",
                        tint = proteinInk,
                        modifier = Modifier.size(44.dp)
                    )
                    Text("Complete!", style = MaterialTheme.typography.titleMedium, color = proteinInk)
                } else {
                    Text(
                        text = mobilityClock(secondsLeft),
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "remaining",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (isFinished) "Great work! Mobility session complete." else currentStep.name,
                    modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                        if (!isFinished) stateDescription = "Step ${stepIndex + 1}, ${currentStep.durationSeconds} seconds"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center
                )
                if (!isFinished) {
                    Text(
                        text = currentStep.cue,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        if (isFinished) {
            Button(
                enabled = !recorded,
                onClick = {
                    if (!recorded) {
                        recorded = true
                        onCompleted(routine.title)
                        onDismiss()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Finish & Check Off Mobility Habit")
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { isPlaying = !isPlaying },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPlaying) "Pause" else "Start")
                }
                OutlinedButton(
                    onClick = { advanceOrFinish() },
                    modifier = Modifier.height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next step")
                    Spacer(Modifier.width(4.dp))
                    Text("Next")
                }
            }
        }
    }
}

internal fun mobilityClock(seconds: Int): String {
    val remaining = seconds.coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", remaining / 60, remaining % 60)
}
