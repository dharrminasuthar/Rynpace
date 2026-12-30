package app.rynpace.github.ui.progress
import app.rynpace.github.data.local.completeEnergy

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.local.*
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.components.FitnessTerm
import app.rynpace.github.ui.components.GlossaryTermHelpButton
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Intent
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.UnifiedFitnessIntelligence
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException

internal enum class Section(val label: String, val sensitive: Boolean = false) {
    TRAINING("Training and workload"), FOOD("Nutrition and targets"), REST("Sleep and resting heart rate"),
    BODY("Body weight and change", true), PAIN("Active pain", true), ROM("Range of motion", true), CYCLE("Cycle counts", true)
}

internal data class ReportFilter(
    val period: StatsPeriod, val sections: Set<Section> = Section.entries.filterNot { it.sensitive }.toSet()
)

internal data class ReportPreview(val text: String) {
    fun shareIntent() = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, "Rynpace report")
}

internal suspend fun CoreMetricRepository.report(filter: ReportFilter, prefs: UserPreferences): ReportPreview =
    withContext(Dispatchers.IO) {
        require(filter.sections.isNotEmpty())
        val period = filter.period
        val enabled = filter.sections
        val end = period.last.toString()
        val biometrics = if (Section.REST in enabled || Section.BODY in enabled)
            getAllBiometricsOnce().filter { it.dateKey in period }.sortedWith(compareBy({ it.dateKey }, { it.recordedAtEpochMs }))
        else emptyList()
        val weightDays = biometrics.filter { it.weightKg != null }.associateBy { it.dateKey }
        // Only emit explicitly selected, structured fields. No diary text, photos, names or file URIs.
        ReportPreview(buildString {
            appendLine("Rynpace · Coach & PT report")
            appendLine("$period · ${period.count} days")
            if (Section.TRAINING in enabled) {
                val strength = getWorkoutsOnce().filter { it.session.dateKey in period }
                val cardio = getAllCardioSessionsOnce().filter { it.dateKey in period }
                val dates = (strength.map { it.session.dateKey } + cardio.map { it.dateKey }).distinct()
                appendLine()
                appendLine("Training · ${dates.size}/${period.count} days")
                appendLine("${strength.size} strength sessions · ${strength.sumOf { it.working.size }} working sets · ${Stat.VOLUME.format(strength.sumOf { it.volume }, prefs)} · ${strength.sumOf { it.session.prCount }} PRs")
                appendLine("${cardio.size} cardio sessions · ${Stat.TIME.format(cardio.sumOf { it.seconds }, prefs)}")
                if (period.count >= 28 && dates.any { it >= period.last.minusDays(27).toString() }) {
                    val load = UnifiedFitnessIntelligence.computeHybridLoadReport(strength, cardio, end)
                    appendLine("Estimated hybrid workload ratio (7 vs 28 days) · ${"%.2f".format(java.util.Locale.US, load.acwr)}")
                }
            }
            if (Section.FOOD in enabled) {
                val meals = database.nutritionDao().observeFoodLogRange(period.first.toString(), end).first()
                val days = meals.groupBy { it.dateKey }
                val profile = observeConfiguredNutritionProfile().first()
                appendLine()
                appendLine("Nutrition · ${days.size}/${period.count} logged days")
                if (days.isNotEmpty()) {
                    val energy = days.values.mapNotNull { it.completeEnergy() }
            appendLine("Avg intake · ${Stat.ENERGY.format(energy.average().takeIf { energy.isNotEmpty() }, prefs)} · ${energy.size} complete days")
                    val protein = days.values.mapNotNull { day ->
                        day.mapNotNull { Stat.PROTEIN.nutrient(it) }.takeIf { it.size == day.size }?.sum()
                    }
                    appendLine("Avg protein · ${Stat.PROTEIN.format(protein.average().takeIf { protein.isNotEmpty() }, prefs)} · ${protein.size} complete days")
                }
                if (profile == null) appendLine("Active Target: Not configured")
                else {
                    appendLine("Active Target: ${profile.calorieTarget} kcal / ${profile.proteinTargetG}g P")
                    if (Section.BODY in enabled && period.count >= 14) {
                        val estimate = UnifiedFitnessIntelligence.computeAdaptiveTdee(profile, meals, biometrics, end, prefs.weightUnit)
                        if (estimate.loggedFoodDays14d >= 7 && estimate.weighInDays14d >= 3) {
                            appendLine("Estimated TDEE · ${estimate.estimatedTdeeKcal} kcal · ${estimate.confidenceLabel} confidence · last 14 days")
                        } else appendLine("Insufficient records for an energy expenditure estimate")
                    }
                }
            }
            if (Section.REST in enabled) {
                appendLine()
                appendLine("Recovery")
                for (metric in listOf(Stat.SLEEP, Stat.RHR)) {
                    val daily = biometrics.mapNotNull { b ->
                        (if (metric == Stat.SLEEP) b.sleepHours else b.restingHrBpm?.toDouble())?.let { b.dateKey to it }
                    }.toMap()
                    appendLine("${metric.title} · ${daily.size}/${period.count} days · avg ${metric.format(daily.values.average().takeIf { daily.isNotEmpty() }, prefs)}")
                }
            }
            if (Section.BODY in enabled) {
                appendLine()
                appendLine("Body weight · ${weightDays.size}/${period.count} days")
                val first = weightDays.values.firstOrNull()?.weightKg
                val last = weightDays.values.lastOrNull()?.weightKg
                if (last != null) appendLine("Latest · ${Stat.WEIGHT.format(last, prefs)}")
                if (weightDays.size > 1 && first != null && last != null) appendLine("Change · ${Stat.WEIGHT.format(last - first, prefs)}")
            }
            if (Section.PAIN in enabled) {
                val injuries = getAllInjuriesOnce().filter { it.active && it.dateKey in period }
                appendLine()
                appendLine("Active pain · ${injuries.size} logs")
                injuries.take(20).forEach { appendLine("${it.dateKey} · ${it.bodyRegion.reportLabel()} · ${it.side.reportLabel()} · ${it.painScale}/10") }
                if (injuries.size > 20) appendLine("Most recent 20 shown")
            }
            if (Section.ROM in enabled) {
                val mobility = getAllMobilityRomLogsOnce().filter { it.dateKey in period }
                appendLine()
                appendLine("Range of motion · ${mobility.size} logs")
                mobility.sortedByDescending { it.dateKey }.take(20).forEach {
                    appendLine("${it.dateKey} · ${it.jointMetric.reportLabel()} · ${it.side.reportLabel()} · ${it.scoreValue} ${it.unit.reportLabel()}")
                }
                if (mobility.size > 20) appendLine("Most recent 20 shown")
            }
            if (Section.CYCLE in enabled) {
                val cycles = getAllCycleLogsOnce().filter { it.dateKey in period }
                appendLine()
                appendLine("Cycle · ${cycles.distinctBy { it.dateKey }.size} logged days · ${cycles.count { it.isPeriodStart }} period starts")
            }
        }.trimEnd())
    }

private fun String.reportLabel() = lineSequence().first().take(64)

@Composable
internal fun CoachReportDialog(vm: ProgressViewModel, prefs: UserPreferences, today: LocalDate,
    selected: StatsPeriod, close: () -> Unit, message: (String) -> Unit) {
    val context = LocalContext.current
    var days by remember { mutableIntStateOf(28) }
    val choices = listOf(7, 28, 30, 90, 0)
    var fields by remember { mutableStateOf(ReportFilter(selected).sections) }
    val filter = ReportFilter(if (days == 0) selected else StatsPeriod.ending(today, days), fields)
    var review by remember(filter, prefs) { mutableStateOf(false) }
    var snapshot by remember(filter, prefs, review) { mutableStateOf<ReportPreview?>(null) }
    LaunchedEffect(filter, prefs, review) {
        if (review) {
            try {
                snapshot = vm.preview(filter, prefs)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                review = false
                message("Unable to prepare report. Try again.")
            }
        }
    }
    val ready = snapshot
    AlertDialog(onDismissRequest = close,
        title = { Text(if (review) "Review report" else "Report settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (review) {
                    if (ready == null) LinearProgressIndicator()
                    else Text(ready.text, Modifier.testTag("report_preview"))
                } else {
                    Caption("Only selected sections will be shared. Names, notes and photos stay private.")
                    StatsChoices(listOf("7 days", "4 weeks", "30 days", "90 days", "Chart dates"),
                        choices.indexOf(days), "report_period") { days = choices[it] }
                    Caption(filter.period.toString())
                    Section.entries.forEach { section ->
                        val enabled = section in fields
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("report_$section")
                            .toggleable(enabled, role = Role.Checkbox) { fields = if (it) fields + section else fields - section },
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(section.label, style = MaterialTheme.typography.bodyMedium)
                                if (section.sensitive) Caption("Sensitive")
                            }
                            Checkbox(enabled, null)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Caption("Energy expenditure estimates require nutrition, body and enough history.", Modifier.weight(1f))
                        GlossaryTermHelpButton(FitnessTerm.TDEE, testTagOverride = "progress_glossary_help_tdee")
                    }
                }
            }
        },
        confirmButton = {
            if (!review) Button({ review = true }, Modifier.testTag("report_review"), enabled = fields.isNotEmpty()) { Text("Review report") }
            else Button({
                if (ready != null) {
                    close()
                    runCatching { context.startActivity(Intent.createChooser(ready.shareIntent(), "Share report")) }
                        .onFailure { message("Could not open the share sheet.") }
                }
            }, Modifier.testTag("report_share"), enabled = ready != null) { Text("Share") }
        },
        dismissButton = { TextButton({ if (review) review = false else close() }, Modifier.testTag("report_back")) {
            Text(if (review) "Edit" else "Cancel")
        } })
}

