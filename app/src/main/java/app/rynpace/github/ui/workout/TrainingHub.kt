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

internal fun LocalDate.caption(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
internal fun LocalDate.weekday(): String = format(DateTimeFormatter.ofPattern("EEEE"))

@Composable
internal fun TrainingTabs(index: Int, choose: (Int) -> Unit) {
    val tabs = listOf(R.string.tr_today, R.string.tr_week, R.string.tr_library, R.string.tr_history, R.string.tr_cardio)
    Box(Modifier.fillMaxWidth().testTag("train_tabs").padding(horizontal = 16.dp)) {
        app.rynpace.github.ui.components.JourneyTabs(tabs.map { label(it) }, index, "training_tab", onSelect = choose)
    }
}

@Composable
internal fun PlanSlot.titleText(catalog: List<PlanRoutine>): String = when {
    rest -> label(R.string.tr_rest)
    else -> resolve(catalog)?.title ?: label(R.string.tr_unknown, title)
}

@Composable
internal fun PlanRoutine.details(): String {
    val sets = specs.sumOf { it.targetSets }
    return label(R.string.tr_plan_line, (sets * 2 + specs.size * 2).toString(), sets.toString(), specs.size.toString())
}

@Composable
internal fun LiftLine(spec: RoutineExerciseSpec, gender: AvatarGender, open: () -> Unit) {
    val meta = remember(spec) { ExerciseGuideCatalog.resolve(spec.name, spec.muscleGroup) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(
                onClick = open,
                role = Role.Button,
                onClickLabel = label(R.string.tr_open_guide, spec.name)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Exercise3DBadgeThumbnail(
            muscleGroup = spec.muscleGroup,
            bundledOffline = true,
            modifier = Modifier.size(44.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(
                spec.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            )
            Text(
                label(
                    R.string.tr_step_line,
                    spec.targetSets.toString(),
                    if (meta.hasVerifiedVisualGuide) label(R.string.tr_guide) else label(R.string.tr_unverified),
                    meta.equipment
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
internal fun TrainingDestinations(
    go: (Int) -> Unit, timer: () -> Unit, plates: () -> Unit, kit: () -> Unit
) {
    app.rynpace.github.ui.components.JourneyGroup {
        app.rynpace.github.ui.components.JourneyRow(Icons.Default.CalendarMonth, label(R.string.ux_week_link),
            label(R.string.ux_week_details), "training_tab_1", first = true) { go(1) }
        app.rynpace.github.ui.components.JourneyRow(Icons.Default.FitnessCenter, label(R.string.ux_library_title),
            label(R.string.ux_library_hint), "training_tab_2", MaterialTheme.colorScheme.secondary) { go(2) }
    }
    app.rynpace.github.ui.components.JourneyGroup {
        app.rynpace.github.ui.components.JourneyRow(Icons.Default.FavoriteBorder, label(R.string.tr_cardio),
            label(R.string.ux_cardio_hint), "training_tab_4", first = true) { go(4) }
        app.rynpace.github.ui.components.JourneyRow(Icons.Default.History, label(R.string.tr_history),
            label(R.string.ux_history_hint), "training_tab_3", MaterialTheme.colorScheme.secondary) { go(3) }
        app.rynpace.github.ui.components.JourneyRow(Icons.Default.Timer, label(R.string.ux_timer),
            "", "open_gym_timer_button", onClick = timer)
        app.rynpace.github.ui.components.JourneyRow(Icons.Default.Calculate, label(R.string.a11y_plate_calculator_title),
            "", "open_plate_calc_button", onClick = plates)
        app.rynpace.github.ui.components.JourneyRow(Icons.Default.Tune, label(R.string.tr_kit),
            "", "training_kit", onClick = kit)
    }
}

@Composable
internal fun DayHeader(
    today: LocalDate, day: LocalDate, plan: TrainingPlan, catalog: List<PlanRoutine>, gender: AvatarGender,
    select: (LocalDate) -> Unit, open: (String) -> Unit, start: () -> Unit,
    startPlanned: (PlanRoutine) -> Unit, guide: (String, String) -> Unit,
    destinations: @Composable () -> Unit = {}
) {
    val slot = plan.slot(day)
    val routine = plan.session(day, catalog)
    val title = slot.titleText(catalog)
    val palette = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PlanWeekStrip(day, plan, catalog, select)
        Box(Modifier.fillMaxWidth().heightIn(min = 214.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black)) {
            BoundedDrawableImage(if (slot.rest) R.drawable.img_hero_plasma_recovery_1797720732537 else R.drawable.rynpace_train,
                null, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(Color(0xFA090A0E), Color(0xCC090A0E), Color(0x33090A0E)))))
            Column(Modifier.fillMaxWidth(.78f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(label(R.string.tr_today_info, if (day == today) label(R.string.tr_today) else day.caption(),
                    label(if (slot.rest) R.string.tr_pause else R.string.tr_strength)).uppercase(),
                    color = Color.White, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
                Text(title.substringBefore(" ("), fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 29.sp, lineHeight = 30.sp, maxLines = 3,
                    overflow = TextOverflow.Ellipsis)
                Text(routine?.details() ?: label(if (slot.rest) R.string.tr_rest_tip else R.string.tr_missing),
                    color = Color.White, style = MaterialTheme.typography.bodySmall)
            if (routine != null && day == today) {
                Button({ startPlanned(routine) }, Modifier.testTag("start_planned").heightIn(min = 48.dp)) {
                    Text(label(R.string.ux_workout_start, routine.title.substringBefore(" (")))
                }
            }
            OutlinedButton(
                onClick = { open(if (routine == null) "assign" else "preview") },
                modifier = Modifier.testTag("train_view_session").heightIn(min = 48.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color(0x88090A0E),
                    contentColor = Color.White
                )
            ) {
                Text(label(if (routine == null) R.string.tr_build else R.string.ux_view_plan), color = Color.White)
            }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(start, Modifier.weight(1f).testTag("start_workout_button").heightIn(min = 48.dp)) {
                Text(label(R.string.ux_start_empty))
            }
        }
        destinations()
        if (routine != null) {
            Text(label(R.string.tr_exercises), style = MaterialTheme.typography.titleLarge)
            Surface(shape = RoundedCornerShape(20.dp), color = palette.surfaceContainer) {
                Column {
                    routine.specs.forEachIndexed { i, spec ->
                        if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp))
                        LiftLine(spec, gender) { guide(spec.name, spec.muscleGroup) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrainingWeek(
    today: LocalDate, day: LocalDate, plan: TrainingPlan, catalog: List<PlanRoutine>, select: (LocalDate) -> Unit,
    open: (String) -> Unit, suggestions: @Composable () -> Unit = {}, create: () -> Unit
) {
    val start = day.minusDays((day.dayOfWeek.value - 1).toLong())
    LazyColumn(Modifier.fillMaxSize().testTag("training_week"), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label(R.string.tr_weekly), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton({ select(day.minusWeeks(1)) }, Modifier.testTag("train_prev")) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, label(R.string.tr_previous))
                }
                TextButton({ select(today) }) { Text(label(R.string.tr_today)) }
                IconButton({ select(day.plusWeeks(1)) }, Modifier.testTag("train_next")) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, label(R.string.tr_next))
                }
            }
            Text(label(R.string.tr_more), color = MaterialTheme.colorScheme.onSurfaceVariant)
            suggestions()
        }
        items(7) { index ->
            val date = start.plusDays(index.toLong())
            val slot = plan.slot(date)
            val current = date == today
            Surface(onClick = { select(date); open("preview") }, Modifier.fillMaxWidth().testTag("week_plan_$date"),
                shape = RoundedCornerShape(18.dp),
                color = if (current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.widthIn(min = 38.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(date.format(DateTimeFormatter.ofPattern("EEE")), style = MaterialTheme.typography.labelMedium)
                        Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(slot.titleText(catalog), style = MaterialTheme.typography.titleMedium)
                        Text(date.caption(), style = MaterialTheme.typography.bodySmall)
                        if (date in plan.dates) Text(label(R.string.tr_alternate), style = MaterialTheme.typography.labelMedium)
                        else if (plan.block?.light(date) == true && !slot.rest) Text(label(R.string.tr_light))
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
        }
        item {
            plan.block?.let { block ->
                Text(label(R.string.tr_range, block.start.caption(), block.start.plusWeeks(block.weeks.toLong()).minusDays(1).caption()))
                if (block.repeat) Text(label(R.string.tr_block_repeat, block.weeks.toString()))
                block.week(day)?.let { Text(label(R.string.tr_period, it.toString(), block.weeks.toString())) }
            }
            FilledTonalButton({ open("block") }, Modifier.fillMaxWidth().testTag("plan_block")) { Text(label(R.string.tr_block)) }
            OutlinedButton({ open("shift") }, Modifier.fillMaxWidth().testTag("plan_shift")) { Text(label(R.string.tr_shift)) }
            TextButton(create, Modifier.fillMaxWidth()) { Text(label(R.string.ux_start_empty)) }
        }
    }
}

@Composable
internal fun PlanWeekStrip(day: LocalDate, plan: TrainingPlan, catalog: List<PlanRoutine>, select: (LocalDate) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val monday = day.minusDays(day.dayOfWeek.value - 1L)
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = maxOf(maxWidth / 7, (48 * scale).dp)
        val scroll = rememberScrollState()
        val index = day.dayOfWeek.value - 1
        LaunchedEffect(index, scroll.maxValue) { if (scroll.maxValue != Int.MAX_VALUE) scroll.scrollTo(scroll.maxValue * index / 6) }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.surfaceContainer).horizontalScroll(scroll)) {
            repeat(7) { offset ->
                val date = monday.plusDays(offset.toLong())
                val selected = date == day
                val description = label(R.string.tr_day, date.caption(), plan.slot(date).titleText(catalog))
                Column(Modifier.width(cell).clip(RoundedCornerShape(16.dp))
                    .background(if (selected) palette.primary else palette.surfaceContainer)
                    .selectable(selected, role = Role.Tab) { select(date) }
                    .semantics { contentDescription = description }.testTag("train_day_$date").padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    val ink = if (selected) palette.onPrimary else palette.onSurface
                    Text(date.format(DateTimeFormatter.ofPattern("EEE")), color = ink, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    Text(date.dayOfMonth.toString(), color = ink, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
