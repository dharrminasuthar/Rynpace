package app.rynpace.github.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.rynpace.github.R
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.platform.HealthConnectSnapshot
import app.rynpace.github.data.preferences.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

internal fun friendlyHealthSourceName(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return "Health Connect"
    val lower = trimmed.lowercase()
    return when {
        "garmin" in lower -> "Garmin Connect"
        "shealth" in lower || "samsung" in lower -> "Samsung Health"
        "fitbit" in lower -> "Fitbit"
        "ouraring" in lower || "oura" in lower -> "Oura Ring"
        "apps.fitness" in lower || "google fit" in lower -> "Google Fit"
        "coremetric" in lower || "rynpace" in lower -> "Rynpace"
        else -> trimmed
    }
}

internal fun HealthConnectSnapshot.sources(now: Long): Map<String, String> {
    fun formatOrigins(raw: String?): String {
        val parts = raw.orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map(::friendlyHealthSourceName)
            .distinct()
        return parts.joinToString().ifEmpty { "Health Connect" }
    }
    fun status(metric: String, present: Boolean, source: String?, time: Long? = null): String = when {
        metric in deniedMetrics -> "Permission required"
        metric in metricErrors -> "Read failed · Try again"
        !present -> "No records in this window"
        else -> listOfNotNull(
            formatOrigins(source),
            if (time != null && now - time > 86_400_000L) "Older than 24 hours" else null
        ).joinToString(" · ")
    }
    return linkedMapOf(
        "Steps" to status("Steps", todaySteps != null, stepOrigins.joinToString().ifEmpty { resolvedSourceSummary }),
        "Sleep" to status("Sleep", lastNightSleepHours != null || sleepEpisodeCount > 0, sleepSourcePackage, sleepEndedAtEpochMs),
        "Weight" to weightMeasurements.firstOrNull().let { status("Weight", it != null, it?.sourcePackage, it?.measuredAtEpochMs) },
        "Resting heart rate" to status("Resting HR", latestRestingHr != null, latestRestingHr?.sourcePackage, latestRestingHr?.measuredAtEpochMs),
        "Heart rate" to status("Heart Rate", latestGeneralHeartRate != null, latestGeneralHeartRate?.sourcePackage, latestGeneralHeartRate?.measuredAtEpochMs)
    )
}

@Composable
internal fun DeviceDiagnostics(prefs: UserPreferences, snapshot: HealthConnectSnapshot?, connected: Boolean,
                               test: (suspend () -> Result<HealthConnectSnapshot>)?) {
    val source = prefs.healthConnectSourcePriority
    var checking by remember(connected, source) { mutableStateOf(false) }
    var checked by remember(connected, source, snapshot) { mutableStateOf<Result<HealthConnectSnapshot>?>(null) }
    LaunchedEffect(checking, source, connected) {
        if (checking && connected && test != null) {
            checked = try { test() } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }
            checking = false
        }
    }
    fun date(t: Long) = if (t <= 0) "Never" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(t))
    Column(Modifier.fillMaxWidth().testTag("device_history"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Sync history", style = MaterialTheme.typography.titleMedium)
        Text("Last import · " + date(prefs.lastHealthRead) + "\nLast export · " + date(prefs.lastHealthWrite))
        if (connected) {
            if (test != null) OutlinedButton({ checking = !checking }, Modifier.testTag("test_sync")) {
                Text(if (checking) "Cancel" else "Test sync without saving")
            }
            if (checked?.isFailure == true) Text("Test failed. Check Health Connect access and try again.")
            else (checked?.getOrNull() ?: snapshot)?.let { snap ->
                Text((if (checked != null) "Test result" else "Last check") + " · " + date(snap.syncedAtEpochMs))
                snap.sources(System.currentTimeMillis()).forEach { (label, status) ->
                    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(status, style = MaterialTheme.typography.bodyMedium)
                }
                val hasSleep = snap.lastNightSleepHours != null || snap.sleepEpisodeCount > 0
                if (snap.todaySteps != null && !hasSleep) {
                    val sleepReason = when {
                        "Sleep" in snap.deniedMetrics -> "Sleep permission is off in Health Connect."
                        "Sleep" in snap.metricErrors -> "Sleep read failed on the last check."
                        else -> "Your companion app synced steps but has not exported sleep to Health Connect yet."
                    }
                    Text(
                        text = "$sleepReason Sleep stays unknown — you can log it manually on Today.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("device_missing_sleep_hint")
                    )
                }
                if (snap.usedStepFallback) Text("Preferred source missing. Using the combined step total.")
            }
        }
        Text("Your watch app must share each measurement with Health Connect. You can still log manually. " +
            "Overlapping step sources use one platform total. Workout imports, sleep stages and HRV are off.",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun CsvReview(selection: CsvExportScope, busy: Boolean, build: suspend (CsvExportScope) -> String) {
    var open by remember(selection) { mutableStateOf(false) }
    OutlinedButton({ open = true }, Modifier.fillMaxWidth().testTag("review_export"), enabled = !busy) {
        Text(stringResource(R.string.profile_export))
    }
    if (!open) return
    var sample by remember(selection) { mutableStateOf<String?>(null) }
    LaunchedEffect(selection) {
        sample = try {
            withContext(Dispatchers.IO) {
                val csv = build(selection)
                val preview = csv.take(1800).lineSequence().take(6).joinToString("\n")
                preview.ifBlank { "No records in this selection." }
            }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { "Preview unavailable. Check your selection and try again." }
    }
    AlertDialog(onDismissRequest = { open = false }, title = { Text(selection.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("First lines only · CSV is unencrypted. Check the selected categories and recipient before sharing.")
                Text(sample ?: "Preparing sample…", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton({ open = false }) { Text(if (sample == null) "Cancel" else "Done") } })
}
