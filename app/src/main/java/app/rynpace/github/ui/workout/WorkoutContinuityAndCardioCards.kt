package app.rynpace.github.ui.workout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.RoutineExerciseSpec
import app.rynpace.github.data.local.WorkoutRoutineEntity
import app.rynpace.github.data.preferences.DistanceUnit
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.ProteinEmerald
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

import app.rynpace.github.data.preferences.WeightUnit

object WorkoutDraftCodec {
    const val CURRENT_VERSION = 2

    fun encode(state: ActiveWorkoutState): String {
        if (!state.isActive) return ""
        val root = JSONObject().apply {
            put("codecVersion", CURRENT_VERSION)
            put("sessionUuid", state.sessionUuid)
            put("draftUnit", state.draftUnit.name)
            put("hasAmbiguousLegacyUnit", state.hasAmbiguousLegacyUnit)
            put("accumulatedActiveMs", state.accumulatedActiveMs.coerceAtLeast(0L))
            put("lastActivityEpochMs", state.lastActivityEpochMs.coerceAtLeast(0L))
            put("isPaused", state.isPaused)
            state.adjustedDurationMinutes?.let { put("adjustedDurationMinutes", it) }
            put("title", state.title)
            put("notes", state.notes)
            put("startedAtMs", state.startedAtMs)
            state.editingSessionId?.let { put("editingSessionId", it) }
            state.editingDateKey?.let { put("editingDateKey", it) }
            state.editingDurationMinutes?.let { put("editingDurationMinutes", it) }
        }
        val exArr = JSONArray()
        state.exercises.forEach { ex ->
            val setsArr = JSONArray()
            ex.sets.forEach { set ->
                setsArr.put(JSONObject().apply {
                    put("localId", set.localId)
                    put("weightKg", set.weightKg)
                    set.canonicalWeightKg?.let { put("canonicalWeightKg", it) }
                    put("inputUnit", set.inputUnit.name)
                    put("reps", set.reps)
                    put("completed", set.completed)
                    put("setType", set.setType)
                    put("rpe", set.rpe)
                })
            }
            exArr.put(JSONObject().apply {
                put("localId", ex.localId)
                put("name", ex.name)
                put("muscleGroup", ex.muscleGroup)
                ex.overloadHint?.let { put("overloadHint", it) }
                ex.targetWeightDisplay?.let { put("targetWeightDisplay", it) }
                ex.targetWeightKg?.let { put("targetWeightKg", it) }
                ex.targetReps?.let { put("targetReps", it) }
                ex.supersetGroup?.let { put("supersetGroup", it) }
                put("sets", setsArr)
            })
        }
        root.put("exercises", exArr)
        return root.toString()
    }

    fun decode(raw: String): ActiveWorkoutState? {
        if (raw.isBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            val codecVersion = root.optInt("codecVersion", 1)
            val isLegacyV1 = codecVersion < CURRENT_VERSION
            val draftUnit = parseWeightUnit(root.optString("draftUnit", ""), WeightUnit.KG)
            val sessionUuid = root.optString("sessionUuid", "").ifBlank {
                java.util.UUID.randomUUID().toString()
            }
            val exArr = root.optJSONArray("exercises") ?: JSONArray()
            val exercises = buildList {
                for (i in 0 until exArr.length()) {
                    val o = exArr.getJSONObject(i)
                    val sArr = o.optJSONArray("sets") ?: JSONArray()
                    val sets = buildList {
                        for (j in 0 until sArr.length()) {
                            val so = sArr.getJSONObject(j)
                            val displayWeight = so.optString("weightKg", "40")
                            val setUnit = parseWeightUnit(so.optString("inputUnit", ""), draftUnit)
                            val canonicalKg = if (!isLegacyV1 && so.has("canonicalWeightKg") && !so.isNull("canonicalWeightKg")) {
                                so.optDouble("canonicalWeightKg").takeIf { it.isFinite() && it >= 0.0 }
                            } else {
                                null
                            }
                            add(
                                DraftSet(
                                    localId = so.optLong("localId", (i * 100 + j + 1).toLong()),
                                    weightKg = displayWeight,
                                    reps = so.optString("reps", "8"),
                                    completed = so.optBoolean("completed", false),
                                    setType = so.optString("setType", "NORMAL"),
                                    rpe = so.optString("rpe", ""),
                                    canonicalWeightKg = canonicalKg,
                                    inputUnit = setUnit
                                )
                            )
                        }
                    }
                    val targetWeightKg = if (o.has("targetWeightKg") && !o.isNull("targetWeightKg")) {
                        o.optDouble("targetWeightKg").takeIf { it.isFinite() && it >= 0.0 }
                    } else {
                        null
                    }
                    add(
                        DraftExercise(
                            localId = o.optLong("localId", (i + 1).toLong()),
                            name = o.optString("name", "Exercise"),
                            muscleGroup = o.optString("muscleGroup", "Full Body"),
                            sets = sets,
                            overloadHint = o.optString("overloadHint", "").takeIf { it.isNotBlank() },
                            targetWeightDisplay = o.optString("targetWeightDisplay", "").takeIf { it.isNotBlank() },
                            targetReps = if (o.has("targetReps")) o.optInt("targetReps").takeIf { it > 0 } else null,
                            supersetGroup = o.optString("supersetGroup", "").takeIf { it.isNotBlank() },
                            targetWeightKg = targetWeightKg
                        )
                    )
                }
            }
            val hasNumericSets = exercises.any { ex -> ex.sets.any { it.weightKg.isNotBlank() } }
            val hasAmbiguousLegacyUnit = if (isLegacyV1) {
                hasNumericSets
            } else {
                root.optBoolean("hasAmbiguousLegacyUnit", false)
            }
            ActiveWorkoutState(
                isActive = true,
                title = root.optString("title", "Strength Session"),
                notes = root.optString("notes", ""),
                startedAtMs = root.optLong("startedAtMs", System.currentTimeMillis()),
                exercises = exercises,
                editingSessionId = if (root.has("editingSessionId")) root.optLong("editingSessionId").takeIf { it > 0L } else null,
                editingDateKey = root.optString("editingDateKey", "").takeIf { it.isNotBlank() },
                editingDurationMinutes = if (root.has("editingDurationMinutes")) root.optInt("editingDurationMinutes").takeIf { it > 0 } else null,
                sessionUuid = sessionUuid,
                draftUnit = draftUnit,
                hasAmbiguousLegacyUnit = hasAmbiguousLegacyUnit,
                accumulatedActiveMs = root.optLong("accumulatedActiveMs", 0L).coerceAtLeast(0L),
                activeSegmentRealtimeMs = null,
                lastActivityEpochMs = root.optLong("lastActivityEpochMs", 0L).coerceAtLeast(0L),
                isPaused = root.optBoolean("isPaused", false),
                adjustedDurationMinutes = if (root.has("adjustedDurationMinutes") && !root.isNull("adjustedDurationMinutes")) {
                    root.optInt("adjustedDurationMinutes", 0).takeIf { it > 0 }
                } else {
                    null
                }
            )
        }.getOrNull()
    }

    private fun parseWeightUnit(raw: String, fallback: WeightUnit): WeightUnit {
        if (raw.isBlank()) return fallback
        return runCatching { WeightUnit.valueOf(raw) }.getOrDefault(fallback)
    }
}

object WeeklySplitScheduleCodec {
    val weekDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    fun todayDayKey(): String {
        return when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "Mon"
            Calendar.TUESDAY -> "Tue"
            Calendar.WEDNESDAY -> "Wed"
            Calendar.THURSDAY -> "Thu"
            Calendar.FRIDAY -> "Fri"
            Calendar.SATURDAY -> "Sat"
            else -> "Sun"
        }
    }

    fun decode(raw: String): Map<String, String> {
        if (raw.isBlank()) {
            return mapOf(
                "Mon" to (CoreMetricDomain.builtInRoutines.getOrNull(0)?.name ?: "Push Day"),
                "Wed" to (CoreMetricDomain.builtInRoutines.getOrNull(1)?.name ?: "Pull Day"),
                "Fri" to (CoreMetricDomain.builtInRoutines.getOrNull(2)?.name ?: "Leg Day")
            )
        }
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                weekDays.forEach { day ->
                    val v = obj.optString(day, "")
                    if (v.isNotBlank()) put(day, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun encode(schedule: Map<String, String>): String {
        val obj = JSONObject()
        weekDays.forEach { day ->
            schedule[day]?.takeIf { it.isNotBlank() }?.let { obj.put(day, it) }
        }
        return obj.toString()
    }

    fun resolveRoutineSpecs(
        routineName: String,
        savedRoutines: List<WorkoutRoutineEntity>
    ): List<RoutineExerciseSpec>? {
        val catalog = PlanRoutine.catalog(savedRoutines)
        return PlanSlot(title = routineName).resolve(catalog)?.specs
    }
}

@Composable
fun LiveOutdoorCardioCard(
    state: OutdoorCardioState,
    distanceUnit: DistanceUnit,
    onSelectActivity: (String) -> Unit,
    onAddDistance: (Double) -> Unit,
    onRecordUnitSplit: (Double) -> Unit,
    onToggleStartPause: () -> Unit,
    onSaveSession: () -> Unit,
    onReset: () -> Unit
) {
    val activities = listOf("Outdoor Run", "Cycling", "Power Walk", "Rowing")
    val selectedActivity = state.selectedActivity
    val isRunning = state.isRunning
    val elapsedSeconds = state.elapsedSeconds
    val distanceKm = state.distanceKm
    val splits = state.splits

    val displayDist = UnitFormatters.kmToDisplay(distanceKm, distanceUnit)
    val paceText = if (displayDist >= 0.05 && elapsedSeconds > 0) {
        val secPerUnit = (elapsedSeconds / displayDist).toInt()
        val min = secPerUnit / 60
        val sec = secPerUnit % 60
        String.format(Locale.US, "%d:%02d /%s", min, sec, distanceUnit.label)
    } else "— /${distanceUnit.label}"

    val stepIncrementKm = if (distanceUnit == DistanceUnit.MI) UnitFormatters.displayToKm(0.5, DistanceUnit.MI) else 0.5
    val unitIncrementKm = if (distanceUnit == DistanceUnit.MI) UnitFormatters.displayToKm(1.0, DistanceUnit.MI) else 1.0

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, HydrationSky.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.DirectionsRun, contentDescription = null, tint = HydrationSky)
                Column {
                    Text("Live Cardio Timer & Pace Splits", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text(
                        text = "Track elapsed time, lap splits & live pace (no background GPS required)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(activities) { act ->
                    FilterChip(
                        selected = selectedActivity == act,
                        onClick = { onSelectActivity(act) },
                        label = { Text(act) }
                    )
                }
            }

            // Live telemetry readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text("Time", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(HydrationSky.copy(alpha = 0.14f))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = UnitFormatters.formatDistance(distanceKm, distanceUnit),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = HydrationSky
                        )
                        Text("Distance", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ProteinEmerald.copy(alpha = 0.12f))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = paceText,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = ProteinEmerald
                        )
                        Text("Avg Pace", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Quick distance increment chips while running or paused
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onAddDistance(stepIncrementKm) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text("+0.5 ${distanceUnit.label}")
                }
                OutlinedButton(
                    onClick = { onRecordUnitSplit(unitIncrementKm) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cardio_mark_unit_split_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("+1 ${distanceUnit.label} Split")
                }
            }

            // Primary playback & save controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onToggleStartPause,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("cardio_live_toggle_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isRunning) "Pause" else if (elapsedSeconds > 0) "Resume" else "Start")
                }

                FilledTonalButton(
                    onClick = onSaveSession,
                    enabled = elapsedSeconds > 0,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("cardio_live_save_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save")
                }

                OutlinedButton(
                    onClick = onReset,
                    enabled = elapsedSeconds > 0 || distanceKm > 0.0 || splits.isNotEmpty(),
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reset live cardio timer", modifier = Modifier.size(18.dp))
                }
            }

            if (splits.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Recorded Splits",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    splits.take(5).forEach { sp ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Split #${sp.splitNumber} (${UnitFormatters.formatDistance(sp.distanceKm, distanceUnit)})",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = String.format(Locale.US, "+%d:%02d (Total %d:%02d)", sp.splitSeconds / 60, sp.splitSeconds % 60, sp.totalSeconds / 60, sp.totalSeconds % 60),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = HydrationSky
                            )
                        }
                    }
                }
            }
        }
    }
}
