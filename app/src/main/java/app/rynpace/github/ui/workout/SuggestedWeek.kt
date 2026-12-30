package app.rynpace.github.ui.workout

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.ExerciseTemplate
import app.rynpace.github.data.local.*
import java.time.LocalDate

internal data class WeekChoice(val date: LocalDate, val slot: PlanSlot, val reason: String, val fixed: Boolean)

internal fun recommendWeek(
    today: LocalDate, plan: TrainingPlan, hasSchedule: Boolean, catalog: List<PlanRoutine>,
    history: List<WorkoutSessionWithSets>, readiness: List<ReadinessLogEntity>, kit: Kit, pain: List<InjuryPainLogEntity>
): List<WeekChoice> {
    val days = (0L..6L).map(today::plusDays)
    val recent = history.filter { it.session.dateKey in today.minusDays(13).toString()..today.toString() }
    val checkIn = readiness.firstOrNull { it.dateKey == today.toString() && it.readinessScore in 0..100 }
    val needsRecovery = checkIn != null &&
        (checkIn.readinessScore < 50 || checkIn.sorenessLevel >= 4 || checkIn.energyLevel <= 2)
    val yesterday = recent.filter { it.session.dateKey == today.minusDays(1).toString() }
    val hard = yesterday.any { it.session.durationMinutes >= 60 || it.sets.count { row -> row.setType != "WARMUP" } >= 12 }
    val used = recent.groupingBy { it.session.title }.eachCount().toMutableMap()
    val protected = days.filter { day -> day in plan.dates ||
        (hasSchedule && TrainingPlan.weekday(day) in plan.template) }.toSet()
    val options = catalog.mapNotNull { routine ->
        var minutes = 0
        val feasible = routine.specs.filter { row ->
            val lift = ExerciseTemplate(row.name, row.muscleGroup)
            val duration = kit.estimate(lift, row.targetSets)
            if (row.targetSets !in 1..50 || !kit.permits(lift, row.targetSets, pain) ||
                minutes + duration > kit.minutes) false else {
                minutes += duration
                true
            }
        }
        if (feasible.isEmpty()) null else routine.ref.copy(override = feasible) to minutes
    }
    val limits = if (recent.isEmpty()) 2 else 3
    var assigned = protected.count { !plan.slot(it).rest }
    var lastWorkout = if (yesterday.isNotEmpty()) today.minusDays(1) else null
    return days.map { day ->
        val completed = recent.firstOrNull { it.session.dateKey == day.toString() }
        fun rest(reason: String) = WeekChoice(day, PlanSlot(), reason, false)
        when {
            completed != null -> {
                lastWorkout = day
                WeekChoice(day, plan.slot(day), "Already logged · no extra session", true)
            }
            day in protected -> {
                val slot = plan.slot(day)
                if (!slot.rest) lastWorkout = day
                val caution = day == today && !slot.rest && (hard || checkIn == null || needsRecovery)
                WeekChoice(day, slot, if (caution) "Scheduled · review recovery before training" else "Your schedule · unchanged", true)
            }
            day == today && hard -> rest("Recovery after a demanding session yesterday")
            day == today && checkIn == null -> rest("No check-in today · assess recovery first")
            day == today && needsRecovery ->
                rest("Recovery suggested from today’s check-in")
            day.minusDays(1) == lastWorkout || (day.plusDays(1) in protected && !plan.slot(day.plusDays(1)).rest) ->
                rest("Recovery between sessions")
            assigned >= limits -> rest("Weekly training limit reached")
            options.isEmpty() -> rest("No suitable routine for your equipment, time and restrictions")
            else -> {
                val (slot, minutes) = options.minBy { (candidate, _) -> used[candidate.title] ?: 0 }
                lastWorkout = day
                assigned++
                used[slot.title] = (used[slot.title] ?: 0) + 1
                val why = if (day == today) "Based on today’s check-in" else "Reassess recovery on the day"
                WeekChoice(day, slot, "$minutes min estimated · $why", false)
            }
        }
    }
}

internal fun applyChoices(plan: TrainingPlan, choices: List<WeekChoice>, skipped: Set<LocalDate>) =
    choices.filterNot { it.fixed }.fold(plan) { next, day ->
        next.assign(day.date, if (day.date in skipped) PlanSlot() else day.slot, false)
    }

@Composable
internal fun SuggestedWeek(today: LocalDate, plan: TrainingPlan, saved: String, catalog: List<PlanRoutine>,
    history: List<WorkoutSessionWithSets>, readiness: List<ReadinessLogEntity>, kit: Kit,
    pain: List<InjuryPainLogEntity>, vm: WorkoutViewModel) {
    var show by remember { mutableStateOf(false) }
    OutlinedButton({ show = true }, Modifier.fillMaxWidth().testTag("suggest_week")) { Text("Suggest my next 7 days") }
    if (!show) return
    val choices = remember(today, plan, saved, catalog, history, readiness, kit, pain) {
        recommendWeek(today, plan, saved.isNotBlank(), catalog, history, readiness, kit, pain)
    }
    var skipped by remember(choices) { mutableStateOf(emptySet<LocalDate>()) }
    val next = applyChoices(plan, choices, skipped)
    AlertDialog(onDismissRequest = { show = false }, title = { Text("Review your week") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("From recent training and current equipment. Only listed exercises are included. Adjust the plan if anything hurts.")
                choices.forEach { day ->
                    val rest = day.slot.rest || day.date in skipped
                    Text("${day.date.caption()} · " + if (rest) "Rest" else day.slot.titleText(catalog),
                        style = MaterialTheme.typography.titleMedium)
                    Text(if (day.date in skipped) "Rest chosen" else day.reason)
                    if (!day.fixed && !day.slot.rest) {
                        if (!rest) Text(day.slot.override.orEmpty().joinToString { "${it.name} × ${it.targetSets}" })
                        TextButton({ skipped = if (rest) skipped - day.date else skipped + day.date }) {
                            Text(if (rest) "Include session" else "Make rest day")
                        }
                    }
                }
                if (choices.all { it.fixed }) Text("These dates already have a plan. Edit them in Week.")
            }
        },
        confirmButton = { Button({ if (show) { show = false; vm.applyPlan(saved, next) } },
            enabled = choices.any { !it.fixed }, modifier = Modifier.testTag("apply_week")) { Text("Apply week") } },
        dismissButton = { TextButton({ show = false }) { Text("Cancel") } })
}
