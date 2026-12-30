package app.rynpace.github.ui.settings

import app.rynpace.github.ui.components.JourneyGroup
import app.rynpace.github.ui.components.JourneyRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.rynpace.github.R
import app.rynpace.github.data.preferences.*
import app.rynpace.github.ui.workout.TrainingKit
import kotlinx.coroutines.launch

@Composable
private fun Destination(icon: ImageVector, title: String, hint: String, tag: String, go: () -> Unit) {
    Surface(onClick = go, modifier = Modifier.fillMaxWidth().testTag(tag), color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    }
}

@Composable
internal fun ProfileHome(
    prefs: UserPreferences, repo: UserPreferencesRepository, kit: (() -> Unit)?,
    details: () -> Unit, section: (String) -> Unit, family: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    ProfileHomeContent(
        prefs = prefs,
        kit = kit,
        details = details,
        section = section,
        family = family,
        onSaveDisplayName = { updated -> scope.launch { repo.saveDisplayName(updated) } }
    )
}

@Composable
internal fun ProfileHomeContent(
    prefs: UserPreferences,
    kit: (() -> Unit)?,
    details: () -> Unit,
    section: (String) -> Unit,
    family: (() -> Unit)? = null,
    onSaveDisplayName: (String) -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val training = remember(prefs.trainingKitJson) { TrainingKit.read(prefs.trainingKitJson) }
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("profile_home")) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = colors.surfaceContainer,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.AccountCircle, null, Modifier.size(44.dp), tint = colors.primary)
                Column(Modifier.weight(1f)) {
                    Text(
                        prefs.displayName.ifBlank { stringResource(R.string.profile_heading) },
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        "On this device · " + prefs.weightUnit.label + " · " + prefs.distanceUnit.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                IconButton({ name = prefs.displayName }) { Icon(Icons.Default.Edit, "Edit display name") }
            }
        }
        JourneyGroup(title = stringResource(R.string.settings_group_plan_targets)) {
            JourneyRow(Icons.Default.Person, stringResource(R.string.profile_details),
                "Measurements, activity and goal · Preview targets", "profile_details", first = true, onClick = details)
            JourneyRow(Icons.Default.GridView, "Focus & modules",
                prefs.focusPreset.label + " · " + prefs.focusPreset.subtitle, "profile_focus_modules") {
                section(SettingsSectionKeys.FOCUS_MODULES)
            }
            JourneyRow(Icons.Default.TrackChanges, "Daily goals", "Steps, nutrition and hydration", "profile_goals") {
                section(SettingsSectionKeys.DAILY_TARGETS)
            }
            if (kit != null) JourneyRow(Icons.Default.FitnessCenter, stringResource(R.string.profile_kit),
                (if (training.atHome) "Home" else "Gym") + " · " + training.active.minutes + " min", "profile_kit", onClick = kit)
            JourneyRow(Icons.Default.Restaurant, "Nutrition preferences", "Food alerts and planning", "profile_food") {
                section(SettingsSectionKeys.SMART_NUTRITION)
            }
            JourneyRow(Icons.Default.Timer, "Workout defaults", "Rest, cues and training", "profile_training") {
                section(SettingsSectionKeys.WORKOUT_DEFAULTS)
            }
        }
        JourneyGroup(title = stringResource(R.string.settings_group_appearance_nav)) {
            JourneyRow(Icons.Default.Palette, "Appearance", "Light, dark and system themes", "profile_appearance", first = true) {
                section(SettingsSectionKeys.APPEARANCE_THEME)
            }
            JourneyRow(Icons.Default.Straighten, "Measurement units", "Weight, distance and water", "profile_units") {
                section(SettingsSectionKeys.UNITS_MEASUREMENTS)
            }
            JourneyRow(Icons.Default.DashboardCustomize, "Customize layout", "Today cards, navigation and Quick Log", "profile_layout") {
                section(SettingsSectionKeys.NAVIGATION)
            }
            JourneyRow(Icons.Default.Notifications, "Reminders and privacy", "Quiet hours and visible information", "profile_alerts") {
                section(SettingsSectionKeys.NOTIFICATIONS_REMINDERS)
            }
        }
        JourneyGroup(title = stringResource(R.string.settings_group_health_ai)) {
            JourneyRow(Icons.Default.Watch, "Health Connect", "Wearables, import history and permissions", "profile_devices", first = true) {
                section(SettingsSectionKeys.HEALTH_CONNECT)
            }
            JourneyRow(Icons.AutoMirrored.Filled.Chat, "AI Coach", "Review the week or plan a meal", "profile_coach",
                onClick = app.rynpace.github.ui.components.LocalAiHubController.current.onOpenAiHub.let { open -> { open(0) } })
            JourneyRow(Icons.Default.Hub, "AI providers & bridge", "Optional · Choose how to share", "profile_ai") {
                section(SettingsSectionKeys.AI_MODELS_BRIDGE)
            }
        }
        JourneyGroup(title = stringResource(R.string.settings_group_data_privacy)) {
            JourneyRow(Icons.Default.Folder, "Exercise guide storage",
                stringResource(R.string.settings_3d_storage_subtitle), "profile_3d_storage", first = true) {
                section(SettingsSectionKeys.STORAGE_3D)
            }
            JourneyRow(Icons.Default.Lock, "App lock", "PIN and device lock", "profile_lock") {
                section(SettingsSectionKeys.PRIVACY_LOCK)
            }
            JourneyRow(Icons.Default.CloudUpload, "Your data", "Backup, restore and CSV migration", "profile_data") {
                section(SettingsSectionKeys.BACKUP_RESTORE)
            }
            JourneyRow(Icons.Default.Security, "Permissions", "Manage Android access", "profile_permissions") {
                section(SettingsSectionKeys.PERMISSIONS)
            }
        }
        JourneyGroup(title = stringResource(R.string.settings_group_family_about)) {
            if (family != null) {
                JourneyRow(Icons.Default.Groups, "Family", "Local groups and Family Packs", "profile_family", first = true, onClick = family)
            }
            JourneyRow(
                Icons.Default.Info,
                stringResource(R.string.settings_about_title),
                stringResource(R.string.settings_about_subtitle),
                "profile_about",
                first = family == null
            ) {
                section(SettingsSectionKeys.ABOUT_RYNPACE)
            }
        }
    }
    name?.let { current ->
        AlertDialog(onDismissRequest = { name = null }, title = { Text("Display name") },
            text = { OutlinedTextField(current, { name = it.take(40) }, singleLine = true, label = { Text("Name on this device") }) },
            confirmButton = { TextButton({ onSaveDisplayName(current); name = null }) { Text("Save") } },
            dismissButton = { TextButton({ name = null }) { Text("Cancel") } })
    }
}

@Composable
internal fun AssistantSetup(open: (Int) -> Unit, close: () -> Unit) {
    var choose by rememberSaveable { mutableStateOf(false) }
    Button({ choose = true }, Modifier.fillMaxWidth().testTag("assistant_setup")) {
        Text(stringResource(R.string.profile_connect))
    }
    if (choose) AlertDialog(onDismissRequest = { choose = false },
        title = { Text("How would you like to use AI?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Destination(Icons.Default.Person, "Use without AI", "Keep logging manually. No account required. Existing connections stay unchanged.", "assistant_skip") {
                    choose = false
                    close()
                }
                Destination(Icons.AutoMirrored.Filled.Chat, "Existing assistant", "Review the prompt, open ChatGPT, Claude or Gemini, then share or paste the answer back. Review it before saving.", "assistant_handoff") {
                    choose = false
                    open(3)
                }
                Destination(Icons.Default.Key, "API key", "Your provider processes selected data. API usage may cost extra even with a subscription.", "assistant_key") {
                    choose = false
                    open(1)
                }
                Destination(Icons.Default.Computer, "Ollama or LM Studio", "Requires a reachable model server. Check the address and test the connection.", "assistant_local") {
                    choose = false
                    open(1)
                }
                Destination(Icons.Default.Settings, "Advanced connections", "Review access and credentials for MCP and REST. Keep the bridge private.", "assistant_bridge") {
                    choose = false
                    open(2)
                }
                Text("Disconnect existing services in Profile → Privacy.", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton({ choose = false }) { Text("Cancel") } })
}

@Composable
internal fun ReminderControls(prefs: UserPreferences, repo: UserPreferencesRepository) {
    val scope = rememberCoroutineScope()
    var edit by rememberSaveable { mutableStateOf<String?>(null) }
    var weight by rememberSaveable { mutableStateOf(false) }
    OutlinedButton({
        edit = prefs.privacy.encode()
        weight = prefs.hideWeightGoal
    }, Modifier.fillMaxWidth().testTag("reminder_privacy")) { Text(stringResource(R.string.profile_controls)) }
    val value = edit?.let { ReminderPrivacy.read(it) } ?: return
    fun set(next: ReminderPrivacy) { edit = next.encode() }
    @Composable fun toggle(label: String, active: Boolean, change: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(active, role = Role.Switch, onValueChange = change),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Switch(active, null)
        }
    }
    @Composable fun hour(label: String, current: Int, change: (Int) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            IconButton({ change((current + 23) % 24) }) { Icon(Icons.Default.Remove, "Earlier $label") }
            Text("%02d:00".format(current))
            IconButton({ change((current + 1) % 24) }) { Icon(Icons.Default.Add, "Later $label") }
        }
    }
    AlertDialog(onDismissRequest = { edit = null }, title = { Text(stringResource(R.string.profile_controls)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                toggle("Mute scheduled reminders", value.quiet) { set(value.copy(quiet = it)) }
                if (value.quiet) {
                    hour("From", value.from) { set(value.copy(from = it, until = if (it == value.until) (it+1)%24 else value.until)) }
                    hour("Until", value.until) { set(value.copy(until = it, from = if (it == value.from) (it+23)%24 else value.from)) }
                    Text("Quiet hours skip reminders. Workout timers still run.")
                }
                toggle("Daily weigh-in", value.weighIn) { set(value.copy(weighIn = it)) }
                if (value.weighIn) {
                    hour("Weigh-in", value.weighHour) { set(value.copy(weighHour = it)) }
                    if (value.mutedAt(value.weighHour)) Text("This time falls within quiet hours.", color = MaterialTheme.colorScheme.error)
                    if (!prefs.notificationsEnabled) Text("Turn on notifications to receive reminders.")
                }
                toggle("Neutral notification wording", value.neutral) { set(value.copy(neutral = it)) }
                toggle("Hide calories on Today and the widget", value.hideCalories) { set(value.copy(hideCalories = it)) }
                toggle("Hide the weight goal card", weight) { weight = it }
                Text("Hiding a card keeps your records. Use the app lock to protect detailed logs.", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton({
            scope.launch {
                repo.saveReminderPrivacy(value)
                repo.setBodyPreferences(weight, prefs.waistMilestoneCm)
                edit = null
            }
        }, enabled = !value.weighIn || !value.mutedAt(value.weighHour)) { Text("Save") } },
        dismissButton = { TextButton({ edit = null }) { Text("Cancel") } })
}
