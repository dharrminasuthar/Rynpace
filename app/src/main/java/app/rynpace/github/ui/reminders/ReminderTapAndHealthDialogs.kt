package app.rynpace.github.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.rynpace.github.CoreMetricTab
import app.rynpace.github.data.platform.ReminderTapDestination
import app.rynpace.github.data.platform.ReminderTapPayload
import app.rynpace.github.data.preferences.CustomTimedReminder
import app.rynpace.github.ui.wellness.HabitWithStatus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment

data class ResolvedReminderRoute(
    val targetTab: CoreMetricTab,
    val payload: ReminderTapPayload,
    val showConfirmationDialog: Boolean,
    val reminderWasDeleted: Boolean,
    val matchedHabit: HabitWithStatus? = null,
    val bannerMessage: String,
    val candidateHabits: List<HabitWithStatus> = emptyList(),
    val linkedHabitMissing: Boolean = false
) {
    val isAmbiguousHabitMatch: Boolean
        get() = matchedHabit == null && candidateHabits.size > 1
}

/**
 * Pure, unit-testable reminder tap router (#137).
 * Maps a tapped notification payload to its destination tab, matching habit (for supplement
 * reminders), and deleted-reminder fallback state without ever auto-logging user entries.
 */
object ReminderTapRouter {

    fun isHealthConnectRationaleAction(action: String?): Boolean {
        return action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" ||
            action == "android.intent.action.VIEW_PERMISSION_USAGE"
    }

    fun resolve(
        payload: ReminderTapPayload,
        customReminders: List<CustomTimedReminder>,
        habits: List<HabitWithStatus>
    ): ResolvedReminderRoute {
        val isCustom = payload.destination == ReminderTapDestination.CUSTOM_SUPPLEMENT ||
            payload.destination == ReminderTapDestination.CUSTOM_FOOD
        val activeReminder = if (isCustom && payload.reminderId.isNotBlank()) {
            customReminders.firstOrNull { it.id == payload.reminderId }
        } else {
            null
        }
        val reminderStillExists = !isCustom ||
            payload.reminderId.isBlank() ||
            activeReminder != null
        val reminderWasDeleted = isCustom && payload.reminderId.isNotBlank() && !reminderStillExists

        return when (payload.destination) {
            ReminderTapDestination.WEIGH_IN -> ResolvedReminderRoute(
                targetTab = CoreMetricTab.STATS, payload = payload, showConfirmationDialog = false,
                reminderWasDeleted = false, bannerMessage = "Open Body to log a measurement."
            )
            ReminderTapDestination.WORKOUT -> ResolvedReminderRoute(
                targetTab = CoreMetricTab.TRAIN,
                payload = payload,
                showConfirmationDialog = false,
                reminderWasDeleted = false,
                bannerMessage = "Workout reminder opened — ready to train."
            )
            ReminderTapDestination.HYDRATION -> ResolvedReminderRoute(
                targetTab = CoreMetricTab.FUEL,
                payload = payload,
                showConfirmationDialog = false,
                reminderWasDeleted = false,
                bannerMessage = "Hydration check-in — log your water in Fuel."
            )
            ReminderTapDestination.MEAL -> ResolvedReminderRoute(
                targetTab = CoreMetricTab.FUEL,
                payload = payload,
                showConfirmationDialog = true,
                reminderWasDeleted = false,
                bannerMessage = "Meal reminder opened — confirm what you ate in Fuel."
            )
            ReminderTapDestination.CUSTOM_SUPPLEMENT -> {
                val linkedHabitId = payload.linkedHabitId?.takeIf { it > 0L }
                    ?: activeReminder?.linkedHabitId?.takeIf { it > 0L }
                val match = resolveHabitMatch(
                    reminderTitle = payload.title,
                    habits = habits,
                    linkedHabitId = linkedHabitId
                )
                val msg = when {
                    reminderWasDeleted ->
                        "This supplement reminder was removed, but you can still review your habits."
                    match.linkedHabitMissing ->
                        "The habit linked to this reminder was removed. Review your habits or add a new one."
                    match.candidateHabits.size > 1 ->
                        "Multiple habits match \"${payload.title.ifBlank { "Check-In" }}\" — choose one to confirm."
                    else ->
                        "Supplement reminder: ${payload.title.ifBlank { "Check-In" }}"
                }
                ResolvedReminderRoute(
                    targetTab = CoreMetricTab.TODAY,
                    payload = payload,
                    showConfirmationDialog = true,
                    reminderWasDeleted = reminderWasDeleted,
                    matchedHabit = match.matchedHabit,
                    bannerMessage = msg,
                    candidateHabits = match.candidateHabits,
                    linkedHabitMissing = match.linkedHabitMissing
                )
            }
            ReminderTapDestination.CUSTOM_FOOD -> {
                val msg = if (reminderWasDeleted) {
                    "This food reminder was removed, but you can still log a meal in Fuel."
                } else {
                    "Food reminder: ${payload.title.ifBlank { "Meal Check-In" }}"
                }
                ResolvedReminderRoute(
                    targetTab = CoreMetricTab.FUEL,
                    payload = payload,
                    showConfirmationDialog = true,
                    reminderWasDeleted = reminderWasDeleted,
                    bannerMessage = msg
                )
            }
        }
    }

    internal data class HabitMatchResult(
        val matchedHabit: HabitWithStatus? = null,
        val candidateHabits: List<HabitWithStatus> = emptyList(),
        val linkedHabitMissing: Boolean = false
    )

    private val reminderTitlePrefixes = listOf(
        "remember to ",
        "supplement: ",
        "reminder: ",
        "daily ",
        "take ",
        "log ",
        "drink ",
        "eat "
    )

    private val wordTokenRegex = Regex("[a-z0-9]+")

    internal fun findMatchingHabit(
        reminderTitle: String,
        habits: List<HabitWithStatus>,
        linkedHabitId: Long? = null
    ): HabitWithStatus? = resolveHabitMatch(reminderTitle, habits, linkedHabitId).matchedHabit

    internal fun resolveHabitMatch(
        reminderTitle: String,
        habits: List<HabitWithStatus>,
        linkedHabitId: Long? = null
    ): HabitMatchResult {
        // 1. Prefer a stable linked habit ID when present; never silently fall back to a different habit if deleted.
        if (linkedHabitId != null && linkedHabitId > 0L) {
            val linked = habits.firstOrNull { it.habit.id == linkedHabitId }
            return if (linked != null) {
                HabitMatchResult(matchedHabit = linked)
            } else {
                HabitMatchResult(matchedHabit = null, candidateHabits = emptyList(), linkedHabitMissing = true)
            }
        }

        val clean = normalizeTitle(reminderTitle)
        if (clean.isBlank() || habits.isEmpty()) return HabitMatchResult()

        // 2. Exact normalized equality on full title across all candidates.
        val exactFull = habits.filter { normalizeTitle(it.habit.name) == clean }
        if (exactFull.size == 1) return HabitMatchResult(matchedHabit = exactFull.single())
        if (exactFull.size > 1) return HabitMatchResult(matchedHabit = null, candidateHabits = exactFull)

        // 3. Strip common reminder action prefixes, then check exact normalized equality across all candidates
        //    before any partial matching so "Take Vitamin D3" always picks "Vitamin D3" over "Vitamin D".
        val stripped = stripReminderPrefixes(clean)
        if (stripped.isNotBlank() && stripped != clean) {
            val exactStripped = habits.filter { normalizeTitle(it.habit.name) == stripped }
            if (exactStripped.size == 1) return HabitMatchResult(matchedHabit = exactStripped.single())
            if (exactStripped.size > 1) return HabitMatchResult(matchedHabit = null, candidateHabits = exactStripped)
        }

        // 4. Token-boundary partial matching only when no exact match exists.
        //    Uses whole alphanumeric tokens so "vitamin d" never matches "vitamin d3".
        val query = stripped.ifBlank { clean }
        val queryTokens = tokenize(query)
        if (queryTokens.isEmpty()) return HabitMatchResult()

        val partialMatches = habits.filter { item ->
            val habitTokens = tokenize(normalizeTitle(item.habit.name))
            if (habitTokens.isEmpty()) return@filter false
            containsOrderedSubsequenceOrAllTokens(habitTokens, queryTokens) ||
                containsOrderedSubsequenceOrAllTokens(queryTokens, habitTokens)
        }

        return when (partialMatches.size) {
            0 -> HabitMatchResult()
            1 -> HabitMatchResult(matchedHabit = partialMatches.single())
            else -> HabitMatchResult(matchedHabit = null, candidateHabits = partialMatches)
        }
    }

    private fun stripReminderPrefixes(normalized: String): String {
        var current = normalized
        var changed = true
        while (changed) {
            changed = false
            for (prefix in reminderTitlePrefixes) {
                if (current.startsWith(prefix)) {
                    current = current.removePrefix(prefix).trim()
                    changed = true
                }
            }
        }
        return current
    }

    private fun tokenize(normalized: String): List<String> =
        wordTokenRegex.findAll(normalized).map { it.value }.toList()

    private fun containsOrderedSubsequenceOrAllTokens(superset: List<String>, subset: List<String>): Boolean {
        if (subset.size > superset.size) return false
        val supSet = superset.toSet()
        return subset.all { it in supSet }
    }

    private fun normalizeTitle(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")
}

/**
 * Privacy & permissions rationale dialog surfaced when Android launches CoreMetric via
 * `ACTION_SHOW_PERMISSIONS_RATIONALE` / `VIEW_PERMISSION_USAGE` or from Settings (#127).
 */
@Composable
fun HealthConnectPermissionsRationaleDialog(
    onDismiss: () -> Unit,
    onOpenHealthConnectSettings: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("hc_permissions_rationale_dialog"),
        title = {
            Text(
                text = "Health Connect Data & Privacy",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "You decide which Health Connect data to share. You can still log entries manually if you decline.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "• Steps (read/write) for daily movement and manual step exports.\n" +
                        "• Sleep Sessions (read) for overnight recovery and sleep trends.\n" +
                        "• Body Weight (read/write) for weight history and optional exports.\n" +
                        "• Heart Rate & Resting Heart Rate (read) for activity and recovery context.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "You can revoke access in Health Connect. Revoking access stops new syncs. Copies already saved in either app remain until you remove them there. Rynpace stores imported records on this device. Exports, AI features and connected tools can share health information outside the app. Review recipients before sharing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("hc_rationale_close_btn")
            ) {
                Text("Got It")
            }
        },
        dismissButton = if (onOpenHealthConnectSettings != null) {
            {
                TextButton(
                    onClick = onOpenHealthConnectSettings,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("hc_rationale_open_settings_btn")
                ) {
                    Text("Manage in Health Connect")
                }
            }
        } else null
    )
}

/**
 * Confirmation dialog presented after tapping a supplement or food reminder (#137).
 * Always requires an explicit user tap before completing a habit or logging a food entry.
 */
@Composable
fun ReminderTapActionDialog(
    route: ResolvedReminderRoute,
    onConfirmToggleHabit: (HabitWithStatus) -> Unit,
    onConfirmCreateAndCompleteHabit: (name: String, note: String) -> Unit,
    onConfirmSearchFood: (query: String) -> Unit,
    onConfirmQuickLogFood: (name: String, calories: Double, proteinG: Double) -> Unit,
    onDismiss: () -> Unit
) {
    val payload = route.payload
    val cleanTitle = payload.title.ifBlank {
        when (payload.destination) {
            ReminderTapDestination.CUSTOM_SUPPLEMENT -> "Supplement Check-In"
            ReminderTapDestination.CUSTOM_FOOD -> "Food Reminder"
            else -> "Meal Check-In"
        }
    }

    var foodNameInput by remember(payload.eventToken) { mutableStateOf(cleanTitle) }
    var foodCaloriesInput by remember(payload.eventToken) { mutableStateOf("") }
    var foodProteinInput by remember(payload.eventToken) { mutableStateOf("") }
    var selectedCandidateHabitId by remember(payload.eventToken) { mutableStateOf<Long?>(null) }
    val selectedCandidateHabit = remember(route.candidateHabits, selectedCandidateHabitId) {
        route.candidateHabits.firstOrNull { it.habit.id == selectedCandidateHabitId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("reminder_tap_action_dialog"),
        title = {
            Text(
                text = when (payload.destination) {
                    ReminderTapDestination.CUSTOM_SUPPLEMENT -> "Supplement Check-In"
                    ReminderTapDestination.CUSTOM_FOOD -> "Food Reminder"
                    else -> "Meal Check-In"
                },
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (route.reminderWasDeleted) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reminder_deleted_notice")
                    ) {
                        Text(
                            text = route.bannerMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Text(
                    text = cleanTitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                if (payload.note.isNotBlank()) {
                    Text(
                        text = payload.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                when (payload.destination) {
                    ReminderTapDestination.CUSTOM_SUPPLEMENT -> {
                        val matched = route.matchedHabit
                        when {
                            matched != null -> {
                                Text(
                                    text = if (matched.completedToday) {
                                        "Habit \"${matched.habit.name}\" is already marked done for today."
                                    } else {
                                        "Confirm below to mark \"${matched.habit.name}\" complete for today."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            route.isAmbiguousHabitMatch -> {
                                Text(
                                    text = "Multiple habits match \"$cleanTitle\". Select the habit to mark complete, or dismiss to open your habit list.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("reminder_ambiguous_habit_notice")
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    route.candidateHabits.forEach { candidate ->
                                        val isSelected = selectedCandidateHabitId == candidate.habit.id
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                            },
                                            border = BorderStroke(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.outlineVariant
                                                }
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("reminder_habit_candidate_${candidate.habit.id}")
                                                .clickable { selectedCandidateHabitId = candidate.habit.id }
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = candidate.habit.name,
                                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = if (isSelected) {
                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        }
                                                    )
                                                    val subtitle = listOf(candidate.habit.category, candidate.habit.targetLabel)
                                                        .filter { it.isNotBlank() }
                                                        .joinToString(" • ")
                                                    if (subtitle.isNotBlank()) {
                                                        Text(
                                                            text = subtitle,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = when {
                                                        candidate.completedToday -> "Done"
                                                        isSelected -> "Selected"
                                                        else -> "Select"
                                                    },
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = if (isSelected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            route.linkedHabitMissing -> {
                                Text(
                                    text = "The habit previously linked to this reminder was deleted. You can add \"$cleanTitle\" as a new habit or dismiss to view your habit list.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("reminder_linked_habit_deleted_notice")
                                )
                            }
                            else -> {
                                Text(
                                    text = "No matching habit exists yet. You can add \"$cleanTitle\" to your daily habits and mark it done, or dismiss.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    ReminderTapDestination.CUSTOM_FOOD,
                    ReminderTapDestination.MEAL -> {
                        Text(
                            text = "Nothing has been logged automatically. Search Fuel or enter calories below to log this item.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = foodNameInput,
                            onValueChange = { foodNameInput = it },
                            label = { Text("Food / Meal Name") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("reminder_food_name_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = foodCaloriesInput,
                                onValueChange = { foodCaloriesInput = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("kcal") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reminder_food_kcal_input")
                            )
                            OutlinedTextField(
                                value = foodProteinInput,
                                onValueChange = { foodProteinInput = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                label = { Text("Protein (g)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reminder_food_protein_input")
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        OutlinedButton(
                            onClick = {
                                val query = foodNameInput.trim().ifBlank { cleanTitle }
                                onConfirmSearchFood(query)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("reminder_search_food_btn"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Search \"$cleanTitle\" in Fuel")
                        }
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (payload.destination) {
                ReminderTapDestination.CUSTOM_SUPPLEMENT -> {
                    val effectiveTarget = route.matchedHabit ?: selectedCandidateHabit
                    when {
                        route.isAmbiguousHabitMatch -> Button(
                            onClick = {
                                effectiveTarget?.let { target ->
                                    if (!target.completedToday) onConfirmToggleHabit(target) else onDismiss()
                                }
                            },
                            enabled = effectiveTarget != null,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("reminder_confirm_habit_btn")
                        ) {
                            Text(
                                when {
                                    effectiveTarget == null -> "Select a Habit"
                                    effectiveTarget.completedToday -> "Done"
                                    else -> "Mark Done"
                                }
                            )
                        }
                        effectiveTarget != null && !effectiveTarget.completedToday -> Button(
                            onClick = { onConfirmToggleHabit(effectiveTarget) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("reminder_confirm_habit_btn")
                        ) {
                            Text("Mark Done")
                        }
                        effectiveTarget != null && effectiveTarget.completedToday -> Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("reminder_done_ok_btn")
                        ) {
                            Text("Done")
                        }
                        else -> Button(
                            onClick = { onConfirmCreateAndCompleteHabit(cleanTitle, payload.note) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("reminder_add_habit_btn")
                        ) {
                            Text("Add Habit")
                        }
                    }
                }
                ReminderTapDestination.CUSTOM_FOOD,
                ReminderTapDestination.MEAL -> {
                    val kcal = foodCaloriesInput.toDoubleOrNull()
                    val protein = foodProteinInput.toDoubleOrNull() ?: 0.0
                    Button(
                        onClick = {
                            if (kcal != null && kcal >= 0.0) {
                                onConfirmQuickLogFood(
                                    foodNameInput.trim().ifBlank { cleanTitle },
                                    kcal,
                                    protein.coerceAtLeast(0.0)
                                )
                            } else {
                                onConfirmSearchFood(foodNameInput.trim().ifBlank { cleanTitle })
                            }
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("reminder_confirm_food_btn")
                    ) {
                        Text(if (kcal != null) "Log Food" else "Open Fuel")
                    }
                }
                else -> Button(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("OK")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("reminder_dismiss_btn")
            ) {
                Text("Dismiss")
            }
        }
    )
}
