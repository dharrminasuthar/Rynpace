package app.rynpace.github.ui.progress

import app.rynpace.github.R

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.local.*
import app.rynpace.github.data.preferences.UserPreferences
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun StatsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
internal fun Caption(copy: String, modifier: Modifier = Modifier) {
    Text(copy, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun StatsChoices(labels: List<String>, selected: Int, tag: String, onSelect: (Int) -> Unit) {
    val overflow = when (tag) {
        "stats_tab" -> R.string.ux_more_sections to R.string.ux_first_sections
        "stats_metric" -> R.string.ux_more_metrics to R.string.ux_first_metrics
        "stats_period" -> R.string.ux_more_periods to R.string.ux_first_periods
        "stats_exercise" -> R.string.ux_more_exercises to R.string.ux_first_exercises
        "stats_activity" -> R.string.ux_more_activities to R.string.ux_first_activities
        else -> R.string.ux_more_dates to R.string.ux_first_dates
    }
    app.rynpace.github.ui.components.JourneyTabs(labels, selected, tag, overflowLabels = overflow, onSelect = onSelect)
}

@Composable
internal fun CustomStatsRange(period: StatsPeriod, today: LocalDate, close: () -> Unit, apply: (StatsPeriod) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var start by remember { mutableStateOf<LocalDate?>(null) }
    val from = start
    // Android's calendar handles locale, large fonts and accessible month/year navigation.
    DisposableEffect(from, today, period) {
        val lastAllowed = from?.plusDays(3659)?.coerceAtMost(today) ?: today
        val initial = if (from == null) period.first.coerceAtMost(today)
            else period.last.coerceIn(from, lastAllowed)
        val picker = android.app.DatePickerDialog(context, { _, year, month, day ->
            val chosen = LocalDate.of(year, month + 1, day)
            if (from == null) start = chosen else apply(StatsPeriod(from, chosen, period.zone))
        }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
        fun millis(day: LocalDate) = day.atStartOfDay(period.zone).toInstant().toEpochMilli()
        picker.setTitle(if (from == null) "Choose start date" else "Through · starting $from")
        picker.datePicker.maxDate = millis(lastAllowed)
        if (from != null) picker.datePicker.minDate = millis(from)
        picker.setOnCancelListener { close() }
        picker.show()
        onDispose { picker.dismiss() }
    }
}

@Composable
internal fun StatsExplorer(
    data: StatsData, page: StatsPage, prefs: UserPreferences, exercise: String?, activity: String?,
    currentGoal: Int, openDiary: (String) -> Unit, openReport: () -> Unit
) {
    var metric by rememberSaveable(page) { mutableStateOf(page.metrics.first()) }
    var secondary by rememberSaveable(page) { mutableStateOf<Stat?>(null) }
    var compare by remember { mutableStateOf(false) }
    val overlay = secondary?.takeIf { it != metric }
    if (compare) {
        val options = (page.metrics + StatsPage.OVERVIEW.metrics + listOf(Stat.WAIST, Stat.MAX, Stat.PROTEIN, Stat.RHR))
            .distinct().filter { it != metric && (it != Stat.MAX || exercise != null) }
        AlertDialog(onDismissRequest = { compare = false }, title = { Text("Compare metrics") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Caption("A second scale shows the last reading on each date. Inspect the original values below the chart.")
                    options.forEach { option ->
                        TextButton({ secondary = option; compare = false }, Modifier.fillMaxWidth().testTag("compare_$option")) {
                            Text(if (option == Stat.MAX) "${option.title} · $exercise" else option.title)
                        }
                    }
                }
            }, confirmButton = { TextButton({ secondary = null; compare = false }) { Text("Remove comparison") } },
            dismissButton = { TextButton({ compare = false }) { Text("Cancel") } })
    }
    StatsCard(metric.title + when (metric) {
        Stat.MAX, Stat.LOAD, Stat.REPS -> exercise?.let { " · $it" }.orEmpty()
        in StatsPage.CARDIO.metrics -> activity?.let { " · $it" }.orEmpty()
        else -> ""
    }) {
        StatsChoices(page.metrics.map { it.title }, page.metrics.indexOf(metric), "stats_metric") {
            metric = page.metrics[it]
        }
        key(data.period, metric, exercise, activity) {
            val trends by produceState<Triple<Trend, Trend, Trend?>?>(null, data, prefs, overlay) {
                value = withContext(Dispatchers.Default) {
                    Triple(data.trend(metric, prefs, exercise, activity),
                        data.trend(metric, prefs, exercise, activity, data.period.previous),
                        overlay?.let { data.trend(it, prefs, exercise, activity) })
                }
            }
            val loaded = trends
            if (loaded == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else TrendChart(loaded.first, loaded.second, loaded.third, prefs,
                metric.goal(prefs, data.profile, currentGoal), openDiary)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ compare = true }, Modifier.weight(1.35f).testTag("stats_compare")) {
                Text("Compare metrics")
            }
            Button(openReport, Modifier.weight(1f).testTag("share_coach_pt_report_btn")) { Text("Report") }
        }
    }
}

@Composable
internal fun TrendChart(
    trend: Trend, prior: Trend?, comparison: Trend?, prefs: UserPreferences, target: Double?,
    openDiary: (String) -> Unit, tag: String = "stats"
) {
    val metric = trend.stat
    val period = trend.period
    var index by remember { mutableIntStateOf(trend.timeline.lastIndex) }
    val current = trend.timeline[index.coerceIn(trend.timeline.indices)]
    val format = { v: Float -> metric.formatDisplay(v.toDouble(), prefs) }
    val points = remember(trend, prefs) { trend.points(prefs) }
    val goal = target?.let { metric.display(it, prefs).toFloat() }
    val accent = MaterialTheme.colorScheme.chartInk(MaterialTheme.colorScheme.primary)
    val secondary = MaterialTheme.colorScheme.chartInk(MaterialTheme.colorScheme.tertiary)
    val extra = remember(trend, comparison, prefs) {
        if (comparison == null) emptyList() else trend.timeline.map { row ->
            comparison.byDay[row.date]?.lastOrNull { it.value != null }?.value?.let { comparison.stat.display(it, prefs).toFloat() }
        }
    }
    val unit = if (metric == Stat.SLEEP) {
        if (period.count == 1) "night" else "nights"
    } else if (period.count == 1) "day" else "days"
    val logs = if (trend.logCount == 1) "1 log" else "${trend.logCount} logs"
    val coverage = "${trend.covered} of ${period.count} $unit · $logs · ${period.count - trend.covered} missing"
    if (trend.rows.isEmpty() && comparison == null) {
        Caption(androidx.compose.ui.res.stringResource(R.string.ux_empty_metric), Modifier.testTag("${tag}_coverage"))
        return
    }
    val mean = metric.format(trend.average, prefs)
    if (trend.known.isNotEmpty() || comparison?.known?.isNotEmpty() == true) {
        if (metric in listOf(Stat.STEPS, Stat.ENERGY, Stat.VOLUME, Stat.SETS, Stat.WATER, Stat.DISTANCE, Stat.TIME)) {
            MetricBarChart(points, accent, MaterialTheme.colorScheme.outlineVariant, targetLineValue = goal, targetLineColor = secondary,
                valueFormatter = format, seriesDescription = metric.title, peakTestTag = "${tag}_peak_label",
                latestTestTag = "${tag}_latest_label", overlay = extra, onInspect = { index = it })
        } else {
            StrengthLineChart(points, accent, MaterialTheme.colorScheme.outlineVariant, valueFormatter = format,
                seriesDescription = metric.title, peakTestTag = "${tag}_peak_label",
                latestTestTag = "${tag}_latest_label", targetLineValue = goal, overlay = extra, onInspect = { index = it })
        }
    } else if (trend.rows.isEmpty()) {
        Text("No readings in this period", style = MaterialTheme.typography.titleSmall)
    } else {
        StatsChoices(trend.timeline.map { it.date }, index, "${tag}_missing") { index = it }
    }
    Caption(coverage, Modifier.testTag("${tag}_coverage"))
    val basis = when (metric) {
        Stat.PACE -> "distance weighted"
        Stat.HEART -> "time weighted"
        else -> if (trend.partial > 0) "complete days only" else "logged values"
    }
    Caption("Average $mean · $basis")
    if (prior != null) {
        val delta = if (trend.average != null && prior.average != null) trend.average - prior.average else null
        val sign = if (delta != null && delta > 0) "+" else ""
        Caption("Prior ${prior.period} · ${prior.covered}/${prior.period.count} $unit · ${metric.format(prior.average, prefs)} · Δ $sign${metric.format(delta, prefs)}")
    }
    if (target != null) Caption("Dashed line · current goal ${metric.format(target, prefs)}")
    if (trend.partial > 0) Caption("${trend.partial} days with incomplete labels. Missing amounts are unknown.")
    if (comparison != null) {
        val m = comparison.stat
        val samples = extra.filterNotNull()
        Text("${m.title} · separate scale · last per day · ${comparison.covered}/${period.count} days",
            color = secondary, style = MaterialTheme.typography.labelMedium)
        Caption("Range ${samples.minOrNull()?.let { m.formatDisplay(it.toDouble(), prefs) } ?: "—"} – ${samples.maxOrNull()?.let { m.formatDisplay(it.toDouble(), prefs) } ?: "—"} · ${comparison.partial} incomplete days")
    }
    if (trend.rows.isNotEmpty() || comparison != null) {
        var sources by remember { mutableStateOf(false) }
        val others = comparison?.byDay?.get(current.date).orEmpty()
        Caption("${current.date} · ${metric.format(current.value, prefs)}" +
            (if (current.missing > 0) " · ${current.missing} labels missing" else "") +
            (comparison?.let { " · ${it.stat.title} " + others.joinToString { r -> it.stat.format(r.value, prefs) }.ifBlank { "—" } }.orEmpty()))
        val entries = current.sources + others.flatMap { it.sources }
        if (entries.isEmpty()) Caption("No source on this date")
        else TextButton({ sources = true }, Modifier.testTag("${tag}_source")) { Text("Inspect records · ${current.date}") }
        if (sources) AlertDialog(onDismissRequest = { sources = false }, title = { Text(current.date) },
            text = { LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(entries) { Text(it, style = MaterialTheme.typography.bodyMedium) }
            } }, confirmButton = { TextButton({ sources = false }) { Text("Close") } },
            dismissButton = {
                if (listOfNotNull(metric, comparison?.stat).any { it.field != null || it == Stat.WATER }) {
                    TextButton({ sources = false; openDiary(current.date) }) { Text("Open diary") }
                }
            })
    }
}

