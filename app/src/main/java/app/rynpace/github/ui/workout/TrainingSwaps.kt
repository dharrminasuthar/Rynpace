package app.rynpace.github.ui.workout

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource as label
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.R
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import app.rynpace.github.data.preferences.*
import app.rynpace.github.ui.components.BoundedDrawableImage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TrainingSwaps(
    source: DraftExercise?, preferred: ExerciseTemplate?, prefs: UserPreferences, vm: WorkoutViewModel,
    injuries: List<InjuryPainLogEntity>, history: List<WorkoutSessionWithSets>, close: () -> Unit
) {
    var raw by rememberSaveable { mutableStateOf(prefs.trainingKitJson) }
    val kit = remember(raw) { TrainingKit.read(raw) }
    val current = kit.active
    var editing by rememberSaveable { mutableStateOf(source == null) }
    var selected by rememberSaveable { mutableStateOf(preferred?.name.orEmpty()) }
    var guiding by rememberSaveable { mutableStateOf(false) }
    var sessionMinutes by rememberSaveable(current.minutes, source?.localId) { mutableIntStateOf(current.minutes) }
    val limits = current.copy(minutes = sessionMinutes)
    val available = source?.let { limits.alternatives(it, injuries) }.orEmpty()
    var acknowledged by rememberSaveable(selected, sessionMinutes) { mutableStateOf(false) }
    // Existing pain-specific suggestions are user-selected alternatives, separate from machine substitutions.
    val manual = preferred?.takeIf { candidate ->
        source != null && current.excluded.none { it.equals(candidate.name, true) } &&
            limits.estimate(candidate, source.sets.count { !it.completed }) <= sessionMinutes &&
            UnifiedFitnessIntelligence.findPainSwapForExercise(candidate.name, candidate.muscleGroup, injuries.filter { it.active }) == null &&
            guideExercises.none { it.name.equals(candidate.name, true) }
    }
    val chosen = available.find { it.name == selected } ?: manual?.takeIf { it.name == selected }
    val pending = source?.sets?.count { !it.completed } ?: 0
    fun adjust(next: Kit) { raw = kit.change(next).encode() }
    fun back() {
        when {
            guiding -> guiding = false
            editing && source != null -> { raw = prefs.trainingKitJson; editing = false }
            else -> close()
        }
    }
    val scroll = rememberScrollState()
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        BackHandler { back() }
        if (guiding && chosen != null) {
            ExerciseFormGuideContent(chosen.name, chosen.muscleGroup, prefs.avatarGender, vm::setAvatarGender,
                { guiding = false }, { guiding = false })
        } else Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 18.dp)
            .padding(bottom = 30.dp).testTag("swap_panel"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label(if (editing) R.string.tr_kit else R.string.tr_swap),
                    Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                IconButton({ back() }) { Icon(Icons.Default.Close, label(R.string.tr_close)) }
            }
            if (editing) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(kit.atHome, { raw = kit.copy(atHome = true).encode() }, { Text(label(R.string.tr_home)) })
                    FilterChip(!kit.atHome, { raw = kit.copy(atHome = false).encode() }, { Text(label(R.string.tr_gym)) })
                }
                Counter(label(R.string.tr_minutes, current.minutes.toString()), current.minutes, 1..240) {
                    adjust(current.copy(minutes = it))
                }
                val duration = label(R.string.tr_duration)
                Slider(current.minutes.toFloat(), { adjust(current.copy(minutes = it.toInt().coerceIn(1, 240))) },
                    valueRange = 1f..240f, modifier = Modifier.semantics { contentDescription = duration })
                Text(label(R.string.tr_gear), style = MaterialTheme.typography.titleMedium)
                val names = androidx.compose.ui.res.stringArrayResource(R.array.training_equipment)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Gear.entries.forEach { gear ->
                        val has = gear in current.gear
                        FilterChip(has, { adjust(current.copy(gear = if (has) current.gear - gear else current.gear + gear)) },
                            { Text(names[gear.ordinal]) }, modifier = Modifier.testTag("gear_${gear.name}"))
                    }
                }
                Text(label(R.string.tr_excluded), style = MaterialTheme.typography.titleMedium)
                var query by rememberSaveable { mutableStateOf("") }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text(label(R.string.tr_find)) })
                LazyColumn(Modifier.height(185.dp)) {
                    items(guideExercises.filter { it.name.contains(query.trim(), true) }) { ex ->
                        val excluded = ex.name in current.excluded
                        Row(Modifier.fillMaxWidth().selectable(excluded, role = Role.Checkbox) {
                            adjust(current.copy(excluded = if (excluded) current.excluded - ex.name else current.excluded + ex.name))
                        }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(excluded, null)
                            Spacer(Modifier.width(12.dp))
                            Text(ex.name)
                        }
                    }
                }
                Button({
                    vm.saveKit(kit)
                    if (source == null) close() else editing = false
                }, Modifier.fillMaxWidth().testTag("save_kit")) { Text(label(R.string.tr_saved)) }
            } else if (source != null) {
                Text(label(R.string.tr_limits, source.name), style = MaterialTheme.typography.titleMedium)
                Text(label(R.string.tr_swap_help))
                OutlinedButton({ editing = true }, Modifier.fillMaxWidth().testTag("edit_kit")) {
                    Text(label(R.string.tr_day, label(if (kit.atHome) R.string.tr_home else R.string.tr_gym),
                        label(R.string.tr_minutes, current.minutes.toString())))
                }
                Text("Time left for this exercise · $sessionMinutes min")
                Slider(sessionMinutes.toFloat(), { sessionMinutes = it.toInt().coerceAtLeast(1) },
                    valueRange = 1f..current.minutes.coerceAtLeast(2).toFloat(),
                    modifier = Modifier.testTag("swap_minutes").semantics { contentDescription = "Minutes available for this exercise" })
                if (injuries.any { it.active }) Text("Known pain triggers are filtered. Stop if a movement hurts.")
                if (available.isEmpty()) {
                    Text(label(R.string.tr_no_swaps))
                    Text("Check your equipment, remaining time and exclusions. You can rest and keep your draft.")
                    OutlinedButton({ close() }, Modifier.fillMaxWidth()) { Text("Rest without replacing") }
                }
                available.forEach { option ->
                    FilterChip(selected == option.name, { selected = option.name }, { Text(option.name) },
                        Modifier.fillMaxWidth().testTag("replace_${option.name}"))
                }
                if (chosen != null) {
                    if (chosen !in available) {
                        Text(label(R.string.tr_injury))
                        FilterChip(acknowledged, { acknowledged = !acknowledged },
                            { Text("Manual choice · I checked the equipment and movement") })
                    } else {
                        Text(if (sameMovement(source.name, chosen.name)) "Similar movement and muscle group"
                            else "Same muscle group · different movement")
                        val names = androidx.compose.ui.res.stringArrayResource(R.array.training_equipment)
                        Text("Equipment · " + limits.equipment(chosen).orEmpty().joinToString { names[it.ordinal] })
                    }
                    LiftLine(RoutineExerciseSpec(chosen.name, chosen.muscleGroup, pending), prefs.avatarGender) { guiding = true }
                    Text(label(R.string.tr_time, current.estimate(chosen, pending).toString()))
                    val prior = remember(history, chosen) {
                        history.asSequence().flatMap { it.sets.asSequence() }
                            .firstOrNull { it.exerciseName.equals(chosen.name, true) && UnifiedFitnessIntelligence.isCompletedWorkingSet(it) }
                    }
                    Text(prior?.let { label(R.string.tr_own, UnitFormatters.formatWeight(it.weightKg, prefs.weightUnit),
                        it.reps.toString()) } ?: label(R.string.tr_no_history))
                    Text(label(R.string.tr_keep), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton({ guiding = true }, Modifier.fillMaxWidth().testTag("swap_guide")) { Text(label(R.string.tr_guide)) }
                    Button({
                        vm.swapExerciseInActive(source.localId, chosen.name, chosen.muscleGroup)
                        close()
                    }, Modifier.fillMaxWidth().testTag("confirm_swap"), enabled = pending > 0 && (chosen in available || acknowledged)) {
                        Text(label(R.string.tr_replace))
                    }
                }
            }
        }
    }
}
