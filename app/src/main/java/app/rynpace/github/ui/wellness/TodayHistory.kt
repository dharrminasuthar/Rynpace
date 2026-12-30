package app.rynpace.github.ui.wellness

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.R
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.platform.WeeklyShareReport
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.local.ReadinessLogEntity
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.ui.components.WeeklyCalendarStrip

internal data class DayHistory(
    val date: String,
    val meals: List<Pair<String, String>>,
    val calories: Int?,
    val water: Int?,
    val steps: Int?,
    val workouts: List<Pair<String, Int>>,
    val check: ReadinessLogEntity? = null
)

@Composable
internal fun CheckInValues(check: ReadinessLogEntity) {
    Text(stringResource(R.string.rp_evidence, check.sleepQuality, check.energyLevel,
        check.sorenessLevel, check.stressLevel), style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun WeekBrowser(
    today: String, logged: Set<String>, viewModel: WellnessViewModel, unit: WaterUnit,
    selected: String, onDateSelected: (String) -> Unit,
    openDiary: (String) -> Unit
) {
    var showingDay by rememberSaveable(today) { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.rp_day), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            IconButton({ onDateSelected(CoreMetricDomain.shiftDateKey(selected, -7)) },
                Modifier.testTag("week_previous")) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.rp_previous))
            }
            TextButton({ onDateSelected(today) }, Modifier.testTag("week_today")) {
                Text(stringResource(R.string.rp_back_today))
            }
            IconButton({ onDateSelected(CoreMetricDomain.shiftDateKey(selected, 7)) },
                Modifier.testTag("week_next")) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.rp_next))
            }
        }
        WeeklyCalendarStrip(
            selectedDateKey = selected,
            activeDateKeys = logged,
            onSelectDateKey = { onDateSelected(it); showingDay = true },
            activityLabel = "activity logged"
        )
        TextButton({ showingDay = true }, Modifier.fillMaxWidth().testTag("review_day")) {
            Text(stringResource(R.string.rp_day_description, stringResource(R.string.rp_week_history),
                CoreMetricDomain.shortDateLabel(selected)))
        }
    }
    if (showingDay) key(selected) {
        val source = remember(viewModel, selected) { viewModel.historyFor(selected) }
        val day by source.collectAsStateWithLifecycle(initialValue = null)
        AlertDialog(
            modifier = Modifier.testTag("today_history"),
            onDismissRequest = { showingDay = false },
            title = { Text(CoreMetricDomain.shortDateLabel(selected)) },
            text = {
                val record = day
                if (record == null) CircularProgressIndicator()
                else DayDetails(record, unit)
            },
            confirmButton = {
                Button(onClick = { showingDay = false; openDiary(selected) },
                    modifier = Modifier.testTag("history_fuel")) { Text(stringResource(R.string.rp_day_open)) }
            },
            dismissButton = { TextButton({ showingDay = false }) { Text(stringResource(R.string.rp_done)) } }
        )
    }
}

@Composable
internal fun DayDetails(day: DayHistory, unit: WaterUnit) {
    val absent = stringResource(R.string.rp_unknown)
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.rp_day_entries, day.calories?.toString() ?: absent,
            day.water?.let { UnitFormatters.formatWater(it, unit) } ?: absent))
        day.meals.forEach { (slot, name) -> Text(stringResource(R.string.rp_day_food_row, slot, name)) }
        HorizontalDivider()
        Text(stringResource(R.string.rp_training), style = MaterialTheme.typography.titleMedium)
        if (day.workouts.isEmpty()) Text(stringResource(R.string.rp_day_none))
        day.workouts.forEach { (title, mins) -> Text(stringResource(R.string.rp_day_session, title, mins)) }
        Text(stringResource(R.string.rp_day_source, day.steps?.toString() ?: absent))
        if (day.steps != null) Text(stringResource(R.string.rp_no_step_origin),
            style = MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        if (day.check != null) CheckInValues(day.check) else Text(stringResource(R.string.rp_no_check))
    }
}

@Composable
internal fun RecapPreview(
    report: WeeklyShareReport,
    prefs: UserPreferences,
    onDismiss: () -> Unit,
    onShare: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss, modifier = Modifier.testTag("recap_preview"),
        title = { Text(stringResource(R.string.rp_preview)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (report.period.isNotBlank()) Text(report.period)
                Text(stringResource(R.string.rp_review_score, report.consistencyScore))
                Text(stringResource(R.string.rp_review_workouts, report.workoutsThisWeek))
                Text(stringResource(R.string.rp_cardio_count, report.cardioCount))
                Text(stringResource(R.string.rp_review_volume,
                    UnitFormatters.formatVolume(report.totalVolumeWeekKg, prefs.weightUnit)))
                Text(stringResource(R.string.rp_review_cal, report.calorieLabel))
                Text(stringResource(R.string.rp_week_food, report.calorieDays))
                Text(stringResource(R.string.rp_review_steps, report.stepLabel))
                Text(stringResource(R.string.rp_step_days, report.stepDays))
                Text(stringResource(R.string.rp_review_weight,
                    report.weightDeltaKg?.let { UnitFormatters.formatWeight(it, prefs.weightUnit) }
                        ?: stringResource(R.string.rp_missing)))
                Text(report.headlineInsight)
            }
        },
        confirmButton = { Button(onShare, Modifier.testTag("share_recap")) { Text(stringResource(R.string.rp_send)) } },
        dismissButton = { TextButton(onDismiss, Modifier.testTag("cancel_recap")) { Text(stringResource(R.string.rp_cancel)) } }
    )
}
