package app.rynpace.github.ui.workout

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class DeviceSession(
    val source: String, val record: String, val start: Long, val end: Long,
    val kcal: Int?, val revision: Long = 0
) {
    init {
        require(source.isNotBlank() && record.isNotBlank() && start < end && (kcal == null || kcal >= 0))
    }
}

internal enum class EnergyChoice { KEEP_LOCAL, DEVICE, SKIP }
internal data class OverlapReview(
    val entry: DeviceSession, val matches: List<WorkoutSessionEntity>, val conflict: Boolean
) {
    val selectable get() = !conflict && matches.size == 1 && entry.kcal != null
    fun preview(choice: EnergyChoice): Int? = when {
        choice == EnergyChoice.DEVICE && selectable -> entry.kcal
        else -> matches.singleOrNull()?.estimatedCaloriesBurned?.takeIf { it > 0 }
    }
}

/** Compare instants, not date keys. A half-open interval excludes sessions touching at one endpoint. */
internal fun overlapReviews(local: List<WorkoutSessionEntity>, incoming: List<DeviceSession>): List<OverlapReview> {
    val reviews = incoming.groupBy { it.source to it.record }.values.map { copies ->
        val version = copies.maxOf { it.revision }
        val latest = copies.filter { it.revision == version }.distinct()
        val item = latest.first()
        val matches = local.filter {
            it.durationMinutes > 0 && it.startedAtEpochMs < item.end &&
                item.start < it.startedAtEpochMs + it.durationMinutes * 60000L
        }
        OverlapReview(item, matches, latest.size != 1)
    }
    val uses = reviews.flatMap { it.matches }.groupingBy { it.id }.eachCount()
    return reviews.map { row ->
        if (row.matches.any { uses.getValue(it.id) > 1 }) row.copy(conflict = true) else row
    }
}

@Composable
internal fun CompareWatch(sessions: List<WorkoutSessionWithSets>) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, Modifier.fillMaxWidth().testTag("watch_compare")) {
        Text("Compare a watch workout")
    }
    if (!open) return
    val zone = ZoneId.systemDefault()
    val format = remember { DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", java.util.Locale.ROOT)
        .withResolverStyle(java.time.format.ResolverStyle.STRICT) }
    fun time(stamp: Long) = Instant.ofEpochMilli(stamp).atZone(zone).format(format)
    var start by remember { mutableStateOf(sessions.firstOrNull()?.let { time(it.session.startedAtEpochMs) }.orEmpty()) }
    var duration by remember { mutableStateOf("") }
    var calories by remember { mutableStateOf("") }
    val instant = runCatching {
        val date = LocalDateTime.parse(start, format)
        date.toInstant(zone.rules.getValidOffsets(date).single()).toEpochMilli()
    }.getOrNull()
    val minutes = duration.toIntOrNull()?.takeIf { it in 1..1440 }
    val energy = calories.toIntOrNull()?.takeIf { it >= 0 }
    val review = remember(sessions, start, minutes, calories) {
        if (instant != null && minutes != null && (energy != null || calories.isBlank())) {
            val watch = DeviceSession("Watch · manual preview", "preview", instant, instant + minutes * 60000L, energy)
            overlapReviews(sessions.map { it.session }, listOf(watch)).single()
        } else null
    }
    var choice by remember(review) { mutableStateOf(EnergyChoice.KEEP_LOCAL) }
    app.rynpace.github.ui.ScrollableFormDialog(onDismissRequest = { open = false }, title = { Text("Watch comparison") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Preview only. Enter a watch reading to compare with strength history. No import or diary changes.")
                OutlinedTextField(start, { start = it }, Modifier.fillMaxWidth(), label = { Text("Local start · YYYY-MM-DD HH:mm") }, singleLine = true)
                OutlinedTextField(duration, { duration = it }, Modifier.fillMaxWidth(), label = { Text("Minutes · 1–1440") }, singleLine = true)
                OutlinedTextField(calories, { calories = it }, Modifier.fillMaxWidth(), label = { Text("Watch kcal · optional") }, singleLine = true)
                when {
                    review == null -> Text("Enter a valid local time and duration. Leave unknown energy blank.")
                    review.matches.isEmpty() -> Text("No matching strength session in history.")
                    else -> {
                        review.matches.forEach {
                            Text("${it.title} · ${time(it.startedAtEpochMs)} · ${it.durationMinutes} min · " +
                                (it.estimatedCaloriesBurned.takeIf { k -> k > 0 }?.let { k -> "$k kcal" } ?: "energy unknown"))
                        }
                        if (review.matches.size > 1) Text("Several sessions overlap. Keep them separate until reviewed.")
                        else {
                            FilterChip(choice == EnergyChoice.KEEP_LOCAL, { choice = EnergyChoice.KEEP_LOCAL }, { Text("Keep local estimate") })
                            FilterChip(choice == EnergyChoice.DEVICE, { choice = EnergyChoice.DEVICE },
                                { Text("Preview watch estimate") }, enabled = review.selectable)
                            val amount = review.preview(choice)
                            Text("Count once · " + (amount?.let { "$it kcal" } ?: "unknown"), Modifier.testTag("preview_energy"))
                        }
                    }
                }
            }
        },
        confirmButton = { Button({ open = false }) { Text("Done") } },
        dismissButton = { TextButton({ choice = EnergyChoice.SKIP; open = false }) { Text("Skip") } })
}
