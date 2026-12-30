package app.rynpace.github.ui.progress
import app.rynpace.github.data.local.hasEnergy

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.local.*
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.ui.components.FitnessTerm
import app.rynpace.github.ui.components.GlossaryTermHelpButton
import java.time.LocalDate

@Composable
internal fun StatsSummary(data: StatsData, prefs: UserPreferences) {
    val body = data.measurements
    val labels = listOf(
        "Strength sessions" to data.sessions.size.toString(),
        "Working sets" to data.workingSets.size.toString(),
        "Training volume" to Stat.VOLUME.format(data.sessions.sumOf { it.volume }, prefs),
        "Avg intake" to Stat.ENERGY.format(data.intake, prefs),
        "Latest weight" to Stat.WEIGHT.format(body.lastOrNull { it.weightKg != null }?.weightKg, prefs),
        "Body fat" to Stat.FAT_PCT.format(body.lastOrNull { it.bodyFatPct != null }?.bodyFatPct, prefs),
        "Resting HR" to Stat.RHR.format(body.lastOrNull { it.restingHrBpm != null }?.restingHrBpm?.toDouble(), prefs),
        "Latest sleep" to Stat.SLEEP.format(body.lastOrNull { it.sleepHours != null }?.sleepHours, prefs),
        "Water logged" to Stat.WATER.format(data.fluid?.toDouble(), prefs),
        "Cardio sessions" to data.cardio.count { it.dateKey in data.period }.toString()
    )
    StatsCard("Period summary") {
        labels.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (label, value) ->
                    Column(Modifier.weight(1f).then(if (label == "Avg intake") Modifier.testTag("stats_avg_intake_card") else Modifier)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp)).padding(12.dp)) {
                        Caption(label)
                        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Caption("Average intake uses complete days only. ${data.meals.groupBy { it.dateKey }.values.count { day -> day.all { it.hasEnergy } }} complete days. Dashes mean no measurement.")
    }
}

@Composable
internal fun Records(data: StatsData, prefs: UserPreferences) {
    StatsCard("Personal records · selected period") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Caption("Estimated 1RM uses weight × (1 + reps / 30), or actual weight for one rep. Each best is independent. Warm-ups excluded.", Modifier.weight(1f))
            GlossaryTermHelpButton(FitnessTerm.ONE_RM, testTagOverride = "progress_glossary_help_1rm")
        }
        if (data.records.isEmpty()) Caption("Complete a working set to see your first record.")
        var all by remember { mutableStateOf(false) }
        data.records.take(if (all) data.records.size else 6).forEach {
            Text(it.exerciseName, style = MaterialTheme.typography.titleSmall)
            Caption("Est. 1RM ${Stat.MAX.format(it.bestEstimated1RmKg.takeIf { kg -> kg > 0 }, prefs)} · Best weight ${Stat.LOAD.format(it.bestWeightKg, prefs)} · Best reps ${it.bestReps}")
        }
        if (data.records.size > 6) TextButton({ all = !all }) { Text(if (all) "Show fewer" else "All records") }
    }
}

@Composable
internal fun CardioRecords(data: StatsData, activity: String?, prefs: UserPreferences, openTrain: () -> Unit) {
    val sessions = data.cardio.filter { it.activityType == activity && it.dateKey in data.period }
    val paced = sessions.filter { it.pace != null }
    val longest = paced.maxByOrNull { it.distanceKm }
    val fastest = paced.minByOrNull { it.pace ?: Double.MAX_VALUE }
    StatsCard(activity ?: "Cardio") {
        if (sessions.isEmpty()) Caption("No sessions for this activity in this period.")
        else {
            Text("${Stat.DISTANCE.format(paced.sumOf { it.distanceKm }.takeIf { it > 0 }, prefs)} · ${Stat.TIME.format(sessions.sumOf { it.seconds }, prefs)}")
            Caption("${paced.size} of ${sessions.size} sessions with distance · only timed distances count toward pace.")
            longest?.let { Caption("Longest · ${Stat.DISTANCE.format(it.distanceKm, prefs)} · ${it.dateKey} #${it.id}") }
            fastest?.let { Caption("Best pace · ${Stat.PACE.format(it.pace, prefs)} · ${it.dateKey} #${it.id}") }
            Caption("Heart rate uses recorded session averages. Inspect a session for split times and manual inputs.")
        }
        OutlinedButton(openTrain) { Text("Open Train") }
    }
}

internal fun supportedRate(state: ProgressUiState, today: LocalDate): Double? {
    val days = state.biometrics.filter { it.weightKg != null }.mapNotNull {
        runCatching { LocalDate.parse(it.dateKey) }.getOrNull()
    }.distinct().sorted().takeLast(14)
    return state.weightWeeklyRateKg?.takeIf { it.isFinite() && days.size >= 3 &&
        days.last() in today.minusDays(7)..today && days.first() <= days.last().minusDays(7) &&
        days.first() >= today.minusDays(90) }
}

@Composable
internal fun BodyMilestones(data: StatsData, exercise: String?, prefs: UserPreferences, update: (Boolean, Double?) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    StatsCard("Body recomposition") {
        Caption("First and latest measurements in this period. Hydration, tape position and technique can change readings.")
        for (metric in listOf(Stat.WEIGHT, Stat.WAIST, Stat.MAX)) {
            val values = remember(data, metric, exercise) {
                data.trend(metric, prefs, exercise, null).known.distinctBy { it.key }
            }
            Text(metric.title + if (metric == Stat.MAX) exercise?.let { " · $it" }.orEmpty() else "",
                style = MaterialTheme.typography.titleSmall)
            Caption(when (values.size) {
                0 -> "No readings"
                1 -> "${values.first().date} · ${metric.format(values.first().value, prefs)} · one reading"
                else -> "${values.first().date} · ${metric.format(values.first().value, prefs)}  →  ${values.last().date} · ${metric.format(values.last().value, prefs)}"
            })
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().toggleable(prefs.hideWeightGoal, role = Role.Switch) {
            update(it, prefs.waistMilestoneCm)
        }, verticalAlignment = Alignment.CenterVertically) {
            Text("Hide weight goal", Modifier.weight(1f))
            Switch(prefs.hideWeightGoal, onCheckedChange = null)
        }
        OutlinedButton({ editing = true }, Modifier.testTag("stats_milestone")) {
            Text("Waist milestone · " + (prefs.waistMilestoneCm?.let { Stat.WAIST.format(it, prefs) } ?: "Set"))
        }
    }
    if (editing) {
        var value by remember(prefs.lengthUnit) {
            mutableStateOf(prefs.waistMilestoneCm?.let { "%.2f".format(java.util.Locale.US, Stat.WAIST.display(it, prefs)) }.orEmpty())
        }
        val cm = value.replace(',', '.').toDoubleOrNull()?.let { UnitFormatters.displayToCm(it, prefs.lengthUnit) }
        val valid = cm != null && cm in 30.0..250.0
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("Waist milestone") }, text = {
            OutlinedTextField(value, { value = it }, singleLine = true, isError = value.isNotBlank() && !valid,
                label = { Text("Waist · ${prefs.lengthUnit.label}") },
                supportingText = { Text("Use ${Stat.WAIST.format(30.0, prefs)} to ${Stat.WAIST.format(250.0, prefs)} or clear to remove.") })
        }, confirmButton = { TextButton({ update(prefs.hideWeightGoal, cm); editing = false },
            enabled = valid || value.isBlank()) { Text("Save") } }, dismissButton = {
            TextButton({ editing = false }) { Text("Cancel") }
        })
    }
}

