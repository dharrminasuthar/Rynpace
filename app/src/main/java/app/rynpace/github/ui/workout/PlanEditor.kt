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

@Composable
internal fun Counter(labelText: String, value: Int, range: IntRange, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(labelText, Modifier.weight(1f))
        IconButton({ change(value - 1) }, enabled = value > range.first) {
            Icon(Icons.Default.Remove, label(R.string.tr_less, labelText))
        }
        IconButton({ change(value + 1) }, enabled = value < range.last) {
            Icon(Icons.Default.Add, label(R.string.tr_more_count, labelText))
        }
    }
}

@Composable
internal fun RoutineChooser(
    catalog: List<PlanRoutine>, day: LocalDate, slot: PlanSlot, choose: (PlanSlot, Boolean) -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    var weekly by rememberSaveable(day) { mutableStateOf(false) }
    val matches = catalog.filter { it.title.contains(search.trim(), true) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label(R.string.tr_scope))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(weekly, { weekly = true }, { Text(label(R.string.tr_every, day.weekday())) },
                Modifier.testTag("assign_weekly"))
            FilterChip(!weekly, { weekly = false }, { Text(label(R.string.tr_only)) }, Modifier.testTag("assign_once"))
        }
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth().testTag("routine_search"),
            label = { Text(label(R.string.tr_search)) }, singleLine = true)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 358.dp).testTag("routine_options")) {
            item {
                TextButton({ choose(PlanSlot(), weekly) }, Modifier.fillMaxWidth().testTag("assign_rest")) {
                    Text(label(R.string.tr_rest))
                }
            }
            if (matches.isEmpty()) item { Text(label(R.string.tr_zero)) }
            items(matches, key = { it.key }) { routine ->
                Row(Modifier.fillMaxWidth().selectable(slot.key == routine.key, role = Role.RadioButton) {
                    choose(routine.ref, weekly)
                }.testTag("assign_${routine.key}").padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(routine.title, style = MaterialTheme.typography.titleMedium)
                        Text(routine.savedId?.let { label(R.string.tr_asset, it.toString(), routine.details()) }
                            ?: label(R.string.tr_preset), style = MaterialTheme.typography.bodySmall)
                    }
                    if (slot.key == routine.key) Icon(Icons.Default.Check, null)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlanEditor(
    initial: String, day: LocalDate, plan: TrainingPlan, catalog: List<PlanRoutine>,
    exercises: List<ExerciseTemplate>, prefs: UserPreferences, vm: WorkoutViewModel, dismiss: () -> Unit
) {
    var page by rememberSaveable { mutableStateOf(initial) }
    var pending by rememberSaveable { mutableStateOf("") }
    var returnPage by rememberSaveable { mutableStateOf(initial) }
    var expected by rememberSaveable { mutableStateOf(prefs.weeklySplitScheduleJson) }
    var focus by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    val slot = plan.slot(day)
    val session = plan.session(day, catalog)
    val editorScroll = rememberScrollState()
    LaunchedEffect(page) { editorScroll.scrollTo(0) }
    fun propose(next: TrainingPlan) {
        expected = prefs.weeklySplitScheduleJson
        pending = next.encode()
        returnPage = page
        page = "confirm"
    }
    fun back() {
        when {
            focus.isNotEmpty() -> focus = ""
            page == "confirm" -> page = returnPage
            page != initial -> page = initial
            else -> dismiss()
        }
    }
    val title = when (page) {
        "assign" -> R.string.tr_choices
        "edit" -> R.string.tr_edit
        "move" -> R.string.tr_destination
        "block" -> R.string.tr_block
        "shift" -> R.string.tr_shift
        "confirm" -> R.string.tr_confirm
        else -> R.string.tr_edit_title
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        BackHandler { back() }
        if (focus.isNotEmpty()) {
            ExerciseFormGuideContent(focus, group, prefs.avatarGender, vm::setAvatarGender, { focus = "" }, { focus = "" })
        } else {
            Column(Modifier.fillMaxWidth().imePadding().verticalScroll(editorScroll)
                .padding(horizontal = 20.dp).padding(bottom = 24.dp).testTag("plan_editor"),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (page != initial) IconButton({ back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, label(R.string.tr_back)) }
                    Text(label(title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(dismiss, Modifier.testTag("plan_close")) { Icon(Icons.Default.Close, label(R.string.tr_close)) }
                }
                Text(label(R.string.tr_day, day.weekday(), day.caption()), color = MaterialTheme.colorScheme.primary)
                when (page) {
                    "assign" -> RoutineChooser(catalog, day, slot) { choice, weekly ->
                        propose(plan.assign(day, choice, weekly))
                    }
                    "move" -> Destination(day, plan, catalog) { propose(it) }
                    "block" -> BlockEditor(day, plan) { propose(it) }
                    "shift" -> {
                        Text(label(R.string.tr_shift_hint))
                        Button({ propose(plan.shift()) }, Modifier.fillMaxWidth().testTag("review_shift")) { Text(label(R.string.tr_shift)) }
                    }
                    "edit" -> session?.let {
                        OccurrenceEditor(it, exercises) { specs -> propose(plan.assign(day, it.ref.copy(override = specs), false)) }
                    }
                    "confirm" -> {
                        val next = remember(pending) { TrainingPlan.read(pending) }
                        if (returnPage == "shift") Text(label(R.string.tr_shift_hint))
                        if (next.block != plan.block) {
                            val block = next.block
                            if (block == null) Text(label(R.string.tr_remove_block))
                            else {
                                Text(label(R.string.tr_range, block.start.caption(), block.start.plusWeeks(block.weeks.toLong()).minusDays(1).caption()))
                                if (block.repeat) Text(label(R.string.tr_block_repeat, block.weeks.toString()))
                                if (block.lightLast) Text(label(R.string.tr_lighter))
                            }
                        }
                        val changed = (plan.dates.keys + next.dates.keys).filter { plan.dates[it] != next.dates[it] }
                        val upcoming = (0L..6L).map(day::plusDays).filter { date ->
                            val key = TrainingPlan.weekday(date)
                            plan.template[key] != next.template[key]
                        }
                        for (date in upcoming) {
                            val key = TrainingPlan.weekday(date)
                            Text(label(R.string.tr_diff, label(R.string.tr_every, date.weekday()),
                                (plan.template[key] ?: PlanSlot()).titleText(catalog),
                                (next.template[key] ?: PlanSlot()).titleText(catalog)))
                        }
                        for (date in changed.sorted()) {
                            Text(label(R.string.tr_diff, date.caption(), plan.slot(date).titleText(catalog),
                                next.slot(date).titleText(catalog)))
                            next.dates[date]?.override?.forEach {
                                Text(label(R.string.tr_set_preview, it.name, it.targetSets.toString()))
                            }
                        }
                        if (changed.isEmpty() && upcoming.isEmpty() && next.block == plan.block) Text(slot.titleText(catalog))
                        Button({ vm.applyPlan(expected, next); dismiss() },
                            Modifier.fillMaxWidth().testTag("commit_plan")) { Text(label(R.string.tr_apply)) }
                        TextButton(dismiss, Modifier.fillMaxWidth().testTag("cancel_plan")) { Text(label(R.string.tr_cancel)) }
                    }
                    else -> {
                        Text(slot.titleText(catalog), style = MaterialTheme.typography.headlineMedium)
                        when {
                            session != null -> {
                                Text(session.details())
                                if (plan.block?.light(day) == true && slot.override == null) Text(label(R.string.tr_light))
                                Text(label(R.string.tr_edit_hint), style = MaterialTheme.typography.bodySmall)
                                OutlinedButton({ page = "edit" }, Modifier.fillMaxWidth().testTag("edit_occurrence")) {
                                    Text(label(R.string.tr_edit))
                                }
                                session.specs.forEach { entry ->
                                    LiftLine(entry, prefs.avatarGender) { group = entry.muscleGroup; focus = entry.name }
                                }
                                if (day != LocalDate.now()) Text(label(R.string.tr_local))
                                Button({
                                    vm.startRoutineWorkout(session.title, session.specs, prefs.weightUnit)
                                    dismiss()
                                }, Modifier.fillMaxWidth().testTag("start_today_split_button"), enabled = session.specs.isNotEmpty()) {
                                    Text(label(R.string.tr_start))
                                }
                                OutlinedButton({ page = "move" }, Modifier.fillMaxWidth().testTag("move_session")) {
                                    Text(label(R.string.tr_move))
                                }
                                TextButton({ propose(plan.assign(day, PlanSlot(), false)) },
                                    Modifier.fillMaxWidth().testTag("skip_session")) { Text(label(R.string.tr_skip)) }
                            }
                            slot.rest -> Text(label(R.string.tr_rest_tip))
                            else -> Text(label(R.string.tr_missing))
                        }
                        FilledTonalButton({ page = "assign" }, Modifier.fillMaxWidth().testTag("edit_plan")) {
                            Text(label(R.string.tr_change))
                        }
                        if (day in plan.dates) TextButton({ propose(plan.copy(dates = plan.dates - day)) },
                            Modifier.fillMaxWidth().testTag("revert_date")) { Text(label(R.string.tr_restore)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Destination(day: LocalDate, plan: TrainingPlan, catalog: List<PlanRoutine>, propose: (TrainingPlan) -> Unit) {
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var pick by rememberSaveable { mutableStateOf("") }
    val start = day.plusWeeks(offset.toLong())
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ offset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, label(R.string.tr_previous)) }
        Text(label(R.string.tr_range, start.caption(), start.plusDays(6).caption()), Modifier.weight(1f))
        IconButton({ offset++ }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, label(R.string.tr_next)) }
    }
    for (d in 0L..6L) {
        val target = start.plusDays(d)
        if (target == day) continue
        val value = plan.slot(target)
        val selected = pick == target.toString()
        TextButton({ pick = target.toString() }, Modifier.fillMaxWidth().testTag("move_to_$target")) {
            Text(label(R.string.tr_day, target.caption(), value.titleText(catalog)))
        }
        if (selected) {
            if (!value.rest) Text(label(R.string.tr_taken))
            Button({ plan.transfer(day, target, catalog, !value.rest)?.let(propose) },
                Modifier.fillMaxWidth().testTag("resolve_move")) {
                Text(label(if (value.rest) R.string.tr_move else R.string.tr_swap_day))
            }
        }
    }
}

@Composable
private fun BlockEditor(day: LocalDate, plan: TrainingPlan, propose: (TrainingPlan) -> Unit) {
    var weeks by rememberSaveable { mutableIntStateOf(plan.block?.weeks ?: 4) }
    var repeat by rememberSaveable { mutableStateOf(plan.block?.repeat ?: true) }
    var light by rememberSaveable { mutableStateOf(plan.block?.lightLast ?: true) }
    Text(label(R.string.tr_block_help))
    Counter(label(R.string.tr_length, weeks.toString()), weeks, 2..12) { weeks = it }
    FilterChip(repeat, { repeat = !repeat }, { Text(label(R.string.tr_repeat)) })
    FilterChip(light, { light = !light }, { Text(label(R.string.tr_lighter)) })
    Button({ propose(plan.copy(block = TrainingBlock(day, weeks, repeat, light))) },
        Modifier.fillMaxWidth().testTag("review_block")) { Text(label(R.string.tr_confirm)) }
    if (plan.block != null) TextButton({ propose(plan.copy(block = null)) }) { Text(label(R.string.tr_remove_block)) }
}

@Composable
private fun OccurrenceEditor(
    routine: PlanRoutine, exercises: List<ExerciseTemplate>, save: (List<RoutineExerciseSpec>) -> Unit
) {
    var raw by rememberSaveable(routine.key) { mutableStateOf(CoreMetricDomain.encodeRoutineSpec(routine.specs)) }
    val list = remember(raw) { CoreMetricDomain.decodeRoutineSpec(raw) }
    var search by rememberSaveable { mutableStateOf("") }
    Text(label(R.string.tr_edit_hint))
    list.forEachIndexed { i, spec ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(spec.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton({ raw = CoreMetricDomain.encodeRoutineSpec(list.filterIndexed { j, _ -> i != j }) }) {
                Icon(Icons.Default.DeleteOutline, label(R.string.tr_remove, spec.name))
            }
        }
        Counter(label(R.string.tr_set, spec.targetSets.toString()), spec.targetSets, 1..8) { count ->
            raw = CoreMetricDomain.encodeRoutineSpec(list.toMutableList().apply { set(i, spec.copy(targetSets = count)) })
        }
    }
    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text(label(R.string.tr_add)) })
    if (search.isNotBlank()) LazyColumn(Modifier.heightIn(max = 220.dp)) {
        items(exercises.filter { it.name.contains(search.trim(), true) }) { lift ->
            TextButton({
                raw = CoreMetricDomain.encodeRoutineSpec(list + RoutineExerciseSpec(lift.name, lift.muscleGroup))
                search = ""
            }, Modifier.fillMaxWidth()) { Text(lift.name) }
        }
    }
    Button({ save(list) }, Modifier.fillMaxWidth().testTag("review_occurrence"), enabled = list.isNotEmpty()) {
        Text(label(R.string.tr_confirm))
    }
}
