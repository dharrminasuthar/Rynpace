package app.rynpace.github.ui.workout

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.AvTimer
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.ProteinEmerald
import java.util.Locale

fun formatRestTime(totalSeconds: Int): String {
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

fun formatStopwatchTime(elapsedMs: Long): String {
    val totalTenths = elapsedMs / 100L
    val tenths = (totalTenths % 10L).toInt()
    val totalSecs = totalTenths / 10L
    val secs = (totalSecs % 60L).toInt()
    val mins = (totalSecs / 60L).toInt()
    return String.format(Locale.US, "%02d:%02d.%d", mins, secs, tenths)
}

/**
 * Compact docked bar shown at the top of an active workout session.
 * Surfaces both the Rest Timer and Gym Stopwatch with 1-tap expand into the full panel.
 */
@Composable
fun GymTimerDockedBar(
    restTimer: RestTimerState,
    stopwatch: StopwatchState,
    defaultRestSeconds: Int,
    vibrationEnabled: Boolean,
    onStartRest: (Int) -> Unit,
    onTogglePauseRest: () -> Unit,
    onAdjustRest: (Int) -> Unit,
    onStopRest: () -> Unit,
    onToggleStopwatch: () -> Unit,
    onOpenFullTimerSheet: (initialMode: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val showStopwatchLive = !restTimer.isActive && (stopwatch.isRunning || stopwatch.elapsedMs > 0L)
    val animatedProgress by animateFloatAsState(
        targetValue = if (restTimer.isActive) restTimer.progress else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "dockedRestProgress"
    )

    val containerColor = when {
        restTimer.isActive && restTimer.secondsLeft <= 3 -> CarbsAmber.copy(alpha = 0.18f)
        restTimer.isActive -> MaterialTheme.colorScheme.primaryContainer
        showStopwatchLive -> ProteinEmerald.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("gym_timer_docked_bar"),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (restTimer.isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        val stackControls = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.35f
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val dockedStatusDescription = when {
                restTimer.isPaused -> "Rest timer paused at ${formatRestTime(restTimer.secondsLeft)}. Open full timer controls."
                restTimer.isActive -> "Rest timer active, ${formatRestTime(restTimer.secondsLeft)} remaining. Open full timer controls."
                showStopwatchLive && stopwatch.isRunning -> "Stopwatch running, ${formatStopwatchTime(stopwatch.elapsedMs)}, ${stopwatch.laps.size} laps. Open full controls."
                showStopwatchLive -> "Stopwatch paused at ${formatStopwatchTime(stopwatch.elapsedMs)}. Open full controls."
                else -> "Rest and stopwatch, default ${defaultRestSeconds} seconds. Open timer controls."
            }
            val headerContent: @Composable (Modifier) -> Unit = { headerMod ->
                Row(
                    modifier = headerMod
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { onOpenFullTimerSheet(if (showStopwatchLive) 1 else 0) }
                        .semantics(mergeDescendants = true) {
                            contentDescription = dockedStatusDescription
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (showStopwatchLive) Icons.Default.AvTimer else Icons.Default.Timer,
                        contentDescription = null,
                        tint = if (showStopwatchLive) ProteinEmerald else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = when {
                                    restTimer.isActive -> "Rest ${formatRestTime(restTimer.secondsLeft)}"
                                    showStopwatchLive -> "Stopwatch ${formatStopwatchTime(stopwatch.elapsedMs)}"
                                    else -> "Rest & Stopwatch"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = if (restTimer.isActive || showStopwatchLive) FontFamily.Monospace else FontFamily.Default
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (vibrationEnabled) {
                                Icon(
                                    imageVector = Icons.Default.Vibration,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Text(
                            text = when {
                                restTimer.isPaused -> "Paused • Tap to open full controls"
                                restTimer.isActive -> restTimer.exerciseLabel?.let { "After $it" } ?: "Alerts follow device settings"
                                showStopwatchLive -> if (stopwatch.isRunning) "Running • ${stopwatch.laps.size} laps" else "Paused • Tap to open laps"
                                else -> "Default ${defaultRestSeconds}s • Tap for stopwatch"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            val actionControls: @Composable () -> Unit = {
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    when {
                        restTimer.isActive -> {
                            TextButton(
                                onClick = { onAdjustRest(15) },
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("+15s")
                            }
                            IconButton(
                                onClick = onTogglePauseRest,
                                modifier = Modifier.testTag("docked_rest_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (restTimer.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = if (restTimer.isPaused) "Resume rest timer" else "Pause rest timer",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            TextButton(
                                onClick = onStopRest,
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.testTag("docked_rest_skip_button")
                            ) {
                                Text("Skip")
                            }
                        }

                        showStopwatchLive -> {
                            IconButton(
                                onClick = onToggleStopwatch,
                                modifier = Modifier.testTag("docked_stopwatch_toggle_button")
                            ) {
                                Icon(
                                    imageVector = if (stopwatch.isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (stopwatch.isRunning) "Pause stopwatch" else "Resume stopwatch",
                                    tint = ProteinEmerald
                                )
                            }
                            IconButton(
                                onClick = { onOpenFullTimerSheet(1) },
                                modifier = Modifier.testTag("docked_timer_expand_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInFull,
                                    contentDescription = "Expand Stopwatch & Rest Timer",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        else -> {
                            listOf(60, 90).forEach { sec ->
                                TextButton(
                                    onClick = { onStartRest(sec) },
                                    contentPadding = PaddingValues(horizontal = 6.dp),
                                    modifier = Modifier.testTag("quick_rest_${sec}s")
                                ) {
                                    Text("${sec}s")
                                }
                            }
                            IconButton(
                                onClick = { onOpenFullTimerSheet(1) },
                                modifier = Modifier.testTag("docked_open_stopwatch_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AvTimer,
                                    contentDescription = "Open Gym Stopwatch",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (stackControls) {
                headerContent(Modifier.fillMaxWidth())
                actionControls()
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    headerContent(Modifier.weight(1f))
                    actionControls()
                }
            }

            if (restTimer.isActive) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clearAndSetSemantics {},
                    color = if (restTimer.secondsLeft <= 3) CarbsAmber else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    drawStopIndicator = {}
                )
            }
        }
    }
}

/**
 * Compact live banner shown on Train -> Workouts when a timer or stopwatch is actively running.
 */
@Composable
fun RunningTimerMiniBanner(
    restTimer: RestTimerState,
    stopwatch: StopwatchState,
    onClick: (initialMode: Int) -> Unit
) {
    if (!restTimer.isActive && !stopwatch.isRunning && stopwatch.elapsedMs == 0L) return

    val showingRest = restTimer.isActive
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick(if (showingRest) 0 else 1) }
            .testTag("running_timer_mini_banner"),
        shape = RoundedCornerShape(16.dp),
        color = if (showingRest) MaterialTheme.colorScheme.primaryContainer else ProteinEmerald.copy(alpha = 0.14f),
        border = BorderStroke(
            1.dp,
            if (showingRest) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else ProteinEmerald.copy(alpha = 0.4f)
        )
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
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (showingRest) Icons.Default.Timer else Icons.Default.AvTimer,
                    contentDescription = null,
                    tint = if (showingRest) MaterialTheme.colorScheme.primary else ProteinEmerald
                )
                Column {
                    Text(
                        text = if (showingRest) {
                            "Rest Timer • ${formatRestTime(restTimer.secondsLeft)}"
                        } else {
                            "Gym Stopwatch • ${formatStopwatchTime(stopwatch.elapsedMs)}"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                    Text(
                        text = "Tap to open controls & vibration alerts",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = "Open",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (showingRest) MaterialTheme.colorScheme.primary else ProteinEmerald
            )
        }
    }
}

/**
 * Full-featured built-in Gym Rest Timer + Set Stopwatch sheet with tactile vibration alert controls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GymTimerPanelSheetContent(
    restTimer: RestTimerState,
    stopwatch: StopwatchState,
    defaultRestSeconds: Int,
    vibrationEnabled: Boolean,
    voiceCuesEnabled: Boolean = true,
    initialMode: Int = 0, // 0 = Rest Timer, 1 = Stopwatch
    onStartRest: (Int) -> Unit,
    onTogglePauseRest: () -> Unit,
    onAdjustRest: (Int) -> Unit,
    onStopRest: () -> Unit,
    onToggleStopwatch: () -> Unit,
    onLapStopwatch: () -> Unit,
    onResetStopwatch: () -> Unit,
    onSelectStopwatchAlertInterval: (Int) -> Unit,
    onToggleVibration: (Boolean) -> Unit,
    onToggleVoiceCues: (Boolean) -> Unit = {}
) {
    var mode by rememberSaveable(initialMode) { mutableIntStateOf(initialMode) }
    var selectedPreset by rememberSaveable(defaultRestSeconds) { mutableIntStateOf(defaultRestSeconds) }

    // Transition-only screen-reader announcements (never fires on every 1s / 0.1s tick)
    var lastRestActive by remember { mutableStateOf(restTimer.isActive) }
    var lastRestPaused by remember { mutableStateOf(restTimer.isPaused) }
    var lastRestThreeSecWarn by remember { mutableStateOf(restTimer.isActive && restTimer.secondsLeft <= 3) }
    var lastStopwatchRunning by remember { mutableStateOf(stopwatch.isRunning) }
    var lastLapCount by remember { mutableIntStateOf(stopwatch.laps.size) }
    var timerAnnouncement by remember { mutableStateOf("") }

    LaunchedEffect(restTimer.isActive, restTimer.isPaused, restTimer.secondsLeft <= 3) {
        val threeSecNow = restTimer.isActive && !restTimer.isPaused && restTimer.secondsLeft in 1..3
        val nextMessage = when {
            restTimer.isActive && !lastRestActive ->
                "Rest timer started for ${formatRestTime(restTimer.totalSeconds)}"
            restTimer.completed && lastRestActive -> "Rest timer complete"
            !restTimer.isActive && lastRestActive -> ""
            restTimer.isActive && restTimer.isPaused && !lastRestPaused ->
                "Rest timer paused at ${formatRestTime(restTimer.secondsLeft)}"
            restTimer.isActive && !restTimer.isPaused && lastRestPaused ->
                "Rest timer resumed"
            threeSecNow && !lastRestThreeSecWarn ->
                "3 seconds remaining"
            else -> null
        }
        if (nextMessage != null) {
            timerAnnouncement = nextMessage
        }
        lastRestActive = restTimer.isActive
        lastRestPaused = restTimer.isPaused
        lastRestThreeSecWarn = threeSecNow
    }

    LaunchedEffect(stopwatch.isRunning, stopwatch.laps.size, stopwatch.elapsedMs == 0L) {
        val nextMessage = when {
            stopwatch.isRunning && !lastStopwatchRunning -> "Stopwatch started"
            !stopwatch.isRunning && lastStopwatchRunning -> "Stopwatch paused"
            stopwatch.laps.size > lastLapCount -> "Lap ${stopwatch.laps.size} recorded"
            stopwatch.elapsedMs == 0L && lastLapCount > 0 && stopwatch.laps.isEmpty() -> "Stopwatch reset"
            else -> null
        }
        if (nextMessage != null) {
            timerAnnouncement = nextMessage
        }
        lastStopwatchRunning = stopwatch.isRunning
        lastLapCount = stopwatch.laps.size
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (timerAnnouncement.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(1.dp)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = timerAnnouncement
                    }
                    .testTag("gym_timer_live_announcement")
            )
        }
        // Header + Vibration & Voice Toggle Pills
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
                Text(
                    text = "Gym Timer & Stopwatch",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "Set rest countdowns, voice cues & precision lap stopwatch",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = vibrationEnabled,
                    onClick = { onToggleVibration(!vibrationEnabled) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (vibrationEnabled) Icons.Default.Vibration else Icons.Default.NotificationsOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(if (vibrationEnabled) "Vibrate On" else "Vibrate Off") },
                    modifier = Modifier.testTag("timer_vibration_toggle_chip")
                )
                FilterChip(
                    selected = voiceCuesEnabled,
                    onClick = { onToggleVoiceCues(!voiceCuesEnabled) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (voiceCuesEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(if (voiceCuesEnabled) "Voice Cues On" else "Voice Off") },
                    modifier = Modifier.testTag("timer_voice_toggle_chip")
                )
            }
        }

        // Mode Switcher: Rest Timer vs Stopwatch
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    Triple(0, "Rest Timer", restTimer.isActive),
                    Triple(1, "Stopwatch", stopwatch.isRunning)
                ).forEach { (idx, label, isLive) ->
                    val selected = mode == idx
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Tab) { mode = idx }
                            .semantics(mergeDescendants = true) {
                                this.selected = selected
                                if (isLive) {
                                    stateDescription = "Active"
                                }
                            }
                            .testTag("gym_timer_tab_${label.lowercase().replace(" ", "_")}"),
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                        shadowElevation = if (selected) 1.dp else 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (isLive) {
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .clearAndSetSemantics {}
                                        .background(if (idx == 0) MaterialTheme.colorScheme.primary else ProteinEmerald)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (mode == 0) {
            val reducedMotion = app.rynpace.github.ui.theme.RynpaceTheme.reducedMotion
            val carbsInk = app.rynpace.github.ui.theme.RynpaceTheme.colors.carbsInk
            val displaySeconds = if (restTimer.isActive) restTimer.secondsLeft else selectedPreset
            val targetProgress = if (restTimer.isActive) restTimer.progress else 1f
            val animatedSweep by animateFloatAsState(
                targetValue = targetProgress,
                animationSpec = tween(durationMillis = if (reducedMotion) 0 else 350),
                label = "restRingSweep"
            )
            val ringColor = when {
                restTimer.isActive && restTimer.secondsLeft <= 3 -> carbsInk
                restTimer.isActive -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            }
            val trackColor = MaterialTheme.colorScheme.surfaceVariant

            val clampedProgress = targetProgress.coerceIn(0f, 1f)
            val restStatusText = when {
                restTimer.completed -> "Rest complete"
                restTimer.isPaused -> "Paused"
                restTimer.isActive && restTimer.secondsLeft <= 3 -> "Get ready!"
                restTimer.isActive -> restTimer.exerciseLabel ?: "Recovering..."
                else -> "Ready to start"
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(196.dp)
                        .semantics(mergeDescendants = true) {
                            progressBarRangeInfo = ProgressBarRangeInfo(clampedProgress, 0f..1f)
                            contentDescription = "Rest timer: ${formatRestTime(displaySeconds)} remaining, $restStatusText"
                            stateDescription = "${(clampedProgress * 100).toInt()} percent remaining"
                        }
                        .testTag("rest_timer_ring_semantics"),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .clearAndSetSemantics {}
                    ) {
                        val strokePx = 12.dp.toPx()
                        val inset = strokePx / 2f
                        val arcSize = androidx.compose.ui.geometry.Size(size.width - strokePx, size.height - strokePx)
                        val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * animatedSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = formatRestTime(displaySeconds),
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = restStatusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (restTimer.isActive && restTimer.secondsLeft <= 3) {
                                carbsInk
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            // Quick Rest Presets
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quick Rest Presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(30, 60, 90, 120, 180).forEach { sec ->
                        val isSelected = if (restTimer.isActive) restTimer.totalSeconds == sec else selectedPreset == sec
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedPreset = sec
                                onStartRest(sec)
                            },
                            label = {
                                Text(if (sec >= 60 && sec % 60 == 0) "${sec / 60}m" else "${sec}s")
                            },
                            modifier = Modifier.testTag("rest_preset_${sec}s")
                        )
                    }
                }
            }

            // Primary Controls: -15s, Start/Pause, +15s, Reset
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        if (restTimer.isActive) onAdjustRest(-15)
                        else selectedPreset = (selectedPreset - 15).coerceAtLeast(15)
                    },
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("rest_minus_15_button"),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Text("-15s")
                }

                Button(
                    onClick = {
                        if (restTimer.isActive) onTogglePauseRest()
                        else onStartRest(selectedPreset)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("rest_primary_action_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = if (restTimer.isActive && !restTimer.isPaused) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            restTimer.isActive && !restTimer.isPaused -> "Pause"
                            restTimer.isPaused -> "Resume"
                            else -> "Start Rest"
                        }
                    )
                }

                OutlinedButton(
                    onClick = {
                        if (restTimer.isActive) onAdjustRest(15)
                        else selectedPreset = (selectedPreset + 15).coerceAtMost(600)
                    },
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("rest_plus_15_button"),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Text("+15s")
                }
            }

            if (restTimer.isActive) {
                TextButton(
                    onClick = onStopRest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("rest_reset_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset / Skip Rest")
                }
            }
        } else {
            // ================= GYM STOPWATCH MODE =================
            val stopwatchStatusSummary = when {
                stopwatch.isRunning && stopwatch.alertIntervalSeconds > 0 ->
                    "Running, vibrates every ${stopwatch.alertIntervalSeconds} seconds"
                stopwatch.isRunning -> "Running, ${stopwatch.laps.size} laps recorded"
                stopwatch.elapsedMs > 0L -> "Paused, ${stopwatch.laps.size} laps recorded"
                else -> "Ready to start"
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        contentDescription = "Gym stopwatch: ${formatStopwatchTime(stopwatch.elapsedMs)}, $stopwatchStatusSummary"
                    }
                    .testTag("stopwatch_display_semantics"),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(
                    1.dp,
                    if (stopwatch.isRunning) ProteinEmerald.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = formatStopwatchTime(stopwatch.elapsedMs),
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        ),
                        color = if (stopwatch.isRunning) ProteinEmerald else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            stopwatch.isRunning && stopwatch.alertIntervalSeconds > 0 ->
                                "Running • Vibrates every ${stopwatch.alertIntervalSeconds}s"
                            stopwatch.isRunning -> "Running • Tap Lap to split sets or holds"
                            stopwatch.elapsedMs > 0L -> "Paused • ${stopwatch.laps.size} lap(s) recorded"
                            else -> "Time planks, isometric holds, TUT sets, or circuits"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Stopwatch Controls: Start/Pause, Lap, Reset
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onToggleStopwatch,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                        .testTag("stopwatch_start_pause_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (stopwatch.isRunning) CarbsAmber else ProteinEmerald,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = if (stopwatch.isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (stopwatch.isRunning) "Pause" else if (stopwatch.elapsedMs > 0L) "Resume" else "Start")
                }

                FilledTonalButton(
                    onClick = onLapStopwatch,
                    enabled = stopwatch.elapsedMs > 0L,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("stopwatch_lap_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Lap")
                }

                OutlinedButton(
                    onClick = onResetStopwatch,
                    enabled = stopwatch.elapsedMs > 0L || stopwatch.laps.isNotEmpty(),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("stopwatch_reset_button"),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reset stopwatch", modifier = Modifier.size(20.dp))
                }
            }

            // Optional Periodic Vibration Alert Interval (for Planks / EMOM / Timed Sets)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Interval Vibration Alert (Planks / Holds / EMOM)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Off", 30 to "Every 30s", 60 to "Every 60s", 90 to "Every 90s").forEach { (sec, label) ->
                        FilterChip(
                            selected = stopwatch.alertIntervalSeconds == sec,
                            onClick = { onSelectStopwatchAlertInterval(sec) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("stopwatch_alert_${sec}s")
                        )
                    }
                }
            }

            // Recorded Laps List
            if (stopwatch.laps.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Recorded Set Splits (${stopwatch.laps.size})",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    stopwatch.laps.take(10).forEach { lap ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Lap ${lap.lapNumber}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "+${formatStopwatchTime(lap.lapDurationMs)}",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatStopwatchTime(lap.totalElapsedMs),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
