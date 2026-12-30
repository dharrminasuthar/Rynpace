package app.rynpace.github.ui.reminders

import app.rynpace.github.ui.confirmRemoval
import app.rynpace.github.ui.ScrollableFormDialog
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.preferences.CustomReminderCodec
import app.rynpace.github.data.preferences.CustomTimedReminder
import app.rynpace.github.data.preferences.ReminderCategory
import app.rynpace.github.data.preferences.ReminderPresetTemplate
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily

/**
 * Reusable card for managing scheduled Supplement & Food reminders (e.g. Magnesium at 9:30 PM,
 * Eat Boiled Eggs at 10:30 AM, Take Multivitamin at 8:00 AM).
 * Used in both Fuel (Nutrition) and Settings -> Notifications & Reminders.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimedSupplementAndFoodRemindersCard(
    reminders: List<CustomTimedReminder>,
    notificationsMasterEnabled: Boolean,
    onAddClick: (defaultCategory: ReminderCategory) -> Unit,
    onEditClick: (CustomTimedReminder) -> Unit,
    onQuickAddPreset: (ReminderPresetTemplate) -> Unit,
    onToggleEnabled: (CustomTimedReminder, Boolean) -> Unit,
    onDeleteReminder: (CustomTimedReminder) -> Unit,
    onPreviewAlert: (CustomTimedReminder) -> Unit,
    modifier: Modifier = Modifier,
    embeddedInSection: Boolean = false
) {
    var filterCategory by remember { mutableStateOf<ReminderCategory?>(null) }
    val filtered = remember(reminders, filterCategory) {
        if (filterCategory == null) reminders
        else reminders.filter { it.category == filterCategory }
    }
    val existingTitlesLower = remember(reminders) {
        reminders.map { it.title.trim().lowercase() }.toSet()
    }
    val featuredPresets = remember(existingTitlesLower, filterCategory) {
        val pool = when (filterCategory) {
            ReminderCategory.SUPPLEMENT -> CustomReminderCodec.supplementPresets
            ReminderCategory.FOOD -> CustomReminderCodec.foodPresets
            null -> listOf(
                CustomReminderCodec.supplementPresets[1], // Take Magnesium
                CustomReminderCodec.foodPresets[0],       // Eat Boiled Eggs
                CustomReminderCodec.supplementPresets[0], // Take Multivitamin
                CustomReminderCodec.supplementPresets[2], // Creatine 5g
                CustomReminderCodec.foodPresets[2]        // Post-Workout Protein Shake
            )
        }
        pool.filter { it.title.lowercase() !in existingTitlesLower }
    }
    val activeCount = reminders.count { it.enabled }

    val innerContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Alarm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Supplement & Food Reminders",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = if (reminders.isEmpty()) {
                                "Schedule magnesium, multivitamin, boiled eggs & meals on time"
                            } else {
                                "$activeCount active of ${reminders.size} scheduled • 100% on-device"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (reminders.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (activeCount > 0 && notificationsMasterEnabled) {
                            ProteinEmerald.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    ) {
                        Text(
                            text = "$activeCount ON",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = TelemetryMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (activeCount > 0 && notificationsMasterEnabled) {
                                ProteinEmerald
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (!notificationsMasterEnabled) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CarbsAmber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, CarbsAmber.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsOff,
                            contentDescription = null,
                            tint = CarbsAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Master notifications are turned off. Enable Notifications in Settings so timed alerts ring.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Category Filter Chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = filterCategory == null,
                    onClick = { filterCategory = null },
                    label = { Text("All (${reminders.size})") },
                    modifier = Modifier.testTag("timed_reminders_filter_all")
                )
                FilterChip(
                    selected = filterCategory == ReminderCategory.SUPPLEMENT,
                    onClick = { filterCategory = ReminderCategory.SUPPLEMENT },
                    leadingIcon = {
                        Icon(Icons.Default.Medication, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = {
                        Text("Supplements (${reminders.count { it.category == ReminderCategory.SUPPLEMENT }})")
                    },
                    modifier = Modifier.testTag("timed_reminders_filter_supplement")
                )
                FilterChip(
                    selected = filterCategory == ReminderCategory.FOOD,
                    onClick = { filterCategory = ReminderCategory.FOOD },
                    leadingIcon = {
                        Icon(Icons.Default.Restaurant, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = {
                        Text("Food (${reminders.count { it.category == ReminderCategory.FOOD }})")
                    },
                    modifier = Modifier.testTag("timed_reminders_filter_food")
                )
            }

            // Scheduled Reminders List
            if (filtered.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = when (filterCategory) {
                                ReminderCategory.SUPPLEMENT -> "No supplement reminders scheduled yet"
                                ReminderCategory.FOOD -> "No food reminders scheduled yet"
                                null -> "No timed supplement or food reminders yet"
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = "Tap a 1-tap preset below (like Magnesium or Boiled Eggs) or create your own custom time.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    filtered.forEach { item ->
                        TimedReminderRow(
                            reminder = item,
                            masterEnabled = notificationsMasterEnabled,
                            onEdit = { onEditClick(item) },
                            onToggle = { enabled -> onToggleEnabled(item, enabled) },
                            onPreview = { onPreviewAlert(item) },
                            onDelete = confirmRemoval(item.id, "reminder ${item.title}", "Removes this schedule. Existing logs will stay in your diary.") { onDeleteReminder(item) }
                        )
                    }
                }
            }

            // 1-Tap Quick-Schedule Presets
            if (featuredPresets.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Quick-Add Timed Presets",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(featuredPresets) { preset ->
                            val chipTint = if (preset.category == ReminderCategory.SUPPLEMENT) HydrationSky else CarbsAmber
                            FilterChip(
                                selected = false,
                                onClick = { onQuickAddPreset(preset) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        tint = chipTint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        text = "${preset.title} • ${systemReminderTime(preset.hour, preset.minute)}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag(
                                    "quick_add_reminder_${preset.title.lowercase().replace(" ", "_")}"
                                )
                            )
                        }
                    }
                }
            }

            // Primary Add CTA
            Button(
                onClick = { onAddClick(filterCategory ?: ReminderCategory.SUPPLEMENT) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("add_timed_reminder_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = when (filterCategory) {
                        ReminderCategory.SUPPLEMENT -> "Add Supplement Reminder"
                        ReminderCategory.FOOD -> "Add Food Reminder"
                        null -> "Add Supplement or Food Reminder"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }

    if (embeddedInSection) {
        Column(modifier = modifier.fillMaxWidth()) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 4.dp)
            )
            Spacer(Modifier.height(6.dp))
            innerContent()
        }
    } else {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                innerContent()
            }
        }
    }
}

@Composable
private fun TimedReminderRow(
    reminder: CustomTimedReminder,
    masterEnabled: Boolean,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onPreview: () -> Unit,
    onDelete: () -> Unit
) {
    val isActive = reminder.enabled && masterEnabled
    val accent = when (reminder.category) {
        ReminderCategory.SUPPLEMENT -> HydrationSky
        ReminderCategory.FOOD -> CarbsAmber
    }
    val categoryIcon = when (reminder.category) {
        ReminderCategory.SUPPLEMENT -> Icons.Default.Medication
        ReminderCategory.FOOD -> Icons.Default.Restaurant
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) {
            accent.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
        },
        border = BorderStroke(
            1.dp,
            if (isActive) accent.copy(alpha = 0.42f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onEdit)
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 6.dp)
                .testTag("timed_reminder_row_${reminder.id}")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = isActive,
                        enabled = masterEnabled,
                        role = Role.Switch,
                        onValueChange = onToggle
                    )
                    .testTag("timed_reminder_switch_${reminder.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Time Pill
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = accent.copy(alpha = if (isActive) 0.18f else 0.08f)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = systemReminderTime(reminder.hour, reminder.minute),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = TelemetryMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = categoryIcon,
                                contentDescription = null,
                                tint = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = reminder.category.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = reminder.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (isActive) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (reminder.note.isNotBlank()) {
                        Text(
                            text = reminder.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = CustomReminderCodec.formatDaysLabel(reminder.daysOfWeek),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Switch(
                    checked = isActive,
                    enabled = masterEnabled,
                    onCheckedChange = null
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                ) {
                    Text("Edit Time", style = MaterialTheme.typography.labelSmall)
                }
                IconButton(
                    onClick = onPreview,
                    modifier = Modifier.testTag("timed_reminder_preview_${reminder.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = "Test notification for ${reminder.title}",
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("timed_reminder_delete_${reminder.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete ${reminder.title}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditTimedReminderDialog(
    initialReminder: CustomTimedReminder?,
    defaultCategory: ReminderCategory = ReminderCategory.SUPPLEMENT,
    onDismiss: () -> Unit,
    onSave: (CustomTimedReminder) -> Unit
) {
    var category by remember(initialReminder, defaultCategory) {
        mutableStateOf(initialReminder?.category ?: defaultCategory)
    }
    var title by remember(initialReminder) {
        mutableStateOf(initialReminder?.title.orEmpty())
    }
    var note by remember(initialReminder) {
        mutableStateOf(initialReminder?.note.orEmpty())
    }
    var hour by remember(initialReminder) {
        androidx.compose.runtime.mutableIntStateOf(initialReminder?.hour ?: if (defaultCategory == ReminderCategory.SUPPLEMENT) 21 else 10)
    }
    var minute by remember(initialReminder) {
        androidx.compose.runtime.mutableIntStateOf(initialReminder?.minute ?: 30)
    }
    var daysOfWeek by remember(initialReminder) {
        mutableStateOf(initialReminder?.daysOfWeek ?: CustomTimedReminder.ALL_DAYS)
    }
    var showExactTimeInput by remember { mutableStateOf(false) }

    val presets = remember(category) {
        if (category == ReminderCategory.SUPPLEMENT) {
            CustomReminderCodec.supplementPresets
        } else {
            CustomReminderCodec.foodPresets
        }
    }

    val quickTimes = remember(category) {
        if (category == ReminderCategory.SUPPLEMENT) {
            listOf(8 to 0, 12 to 30, 19 to 0, 21 to 30, 22 to 0)
        } else {
            listOf(8 to 0, 10 to 30, 13 to 0, 16 to 0, 19 to 30)
        }
    }

    ScrollableFormDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (category == ReminderCategory.SUPPLEMENT) {
                        Icons.Default.Medication
                    } else {
                        Icons.Default.Restaurant
                    },
                    contentDescription = null,
                    tint = if (category == ReminderCategory.SUPPLEMENT) HydrationSky else CarbsAmber
                )
                Text(
                    text = if (initialReminder == null) "New Timed Reminder" else "Edit Timed Reminder",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Category selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReminderCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (cat == ReminderCategory.SUPPLEMENT) {
                                        Icons.Default.Medication
                                    } else {
                                        Icons.Default.Restaurant
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(cat.label) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reminder_dialog_cat_${cat.name.lowercase()}")
                        )
                    }
                }

                // Quick-fill presets
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Quick Fill",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(presets) { preset ->
                            FilterChip(
                                selected = title.equals(preset.title, ignoreCase = true),
                                onClick = {
                                    title = preset.title
                                    note = preset.note
                                    hour = preset.hour
                                    minute = preset.minute
                                    showExactTimeInput = false
                                },
                                label = { Text(preset.title, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                // Title
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = {
                        Text(
                            if (category == ReminderCategory.SUPPLEMENT) {
                                "Supplement Name (e.g., Magnesium, Multivitamin)"
                            } else {
                                "Food or Meal (e.g., Eat Boiled Eggs)"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reminder_dialog_title_input")
                )

                // Note / Dosage
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = {
                        Text(
                            if (category == ReminderCategory.SUPPLEMENT) {
                                "Dosage / Note (optional, e.g., 400mg before bed)"
                            } else {
                                "Portion / Note (optional, e.g., 3 boiled eggs)"
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reminder_dialog_note_input")
                )

                // Scheduled Time Display & Picker
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = "Reminder Time",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = systemReminderTime(hour, minute),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = TelemetryMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { showExactTimeInput = !showExactTimeInput },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("reminder_dialog_custom_time_toggle")
                            ) {
                                Text(
                                    text = if (showExactTimeInput) "Use Presets" else "Custom Time",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }

                        if (!showExactTimeInput) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Fast +/- 15 min adjustment
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(-60 to "-1h", -15 to "-15m", 15 to "+15m", 60 to "+1h").forEach { (deltaMin, label) ->
                                        OutlinedButton(
                                            onClick = {
                                                val total = ((hour * 60 + minute + deltaMin) % 1440 + 1440) % 1440
                                                hour = total / 60
                                                minute = total % 60
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(0.dp)
                                        ) {
                                            Text(label, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    quickTimes.forEach { (qHour, qMin) ->
                                        FilterChip(
                                            selected = hour == qHour && minute == qMin,
                                            onClick = {
                                                hour = qHour
                                                minute = qMin
                                            },
                                            label = {
                                                Text(
                                                    systemReminderTime(qHour, qMin),
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            val clock24 = use24HourClock()
                            val timeInputState = androidx.compose.runtime.key(clock24) { rememberTimePickerState(
                                initialHour = hour,
                                initialMinute = minute,
                                is24Hour = clock24
                            ) }
                            androidx.compose.runtime.LaunchedEffect(timeInputState.hour, timeInputState.minute) {
                                hour = timeInputState.hour
                                minute = timeInputState.minute
                            }
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                TimeInput(state = timeInputState)
                            }
                        }
                    }
                }

                // Repeat Days
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Repeat Days",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = CustomReminderCodec.formatDaysLabel(daysOfWeek),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = daysOfWeek == CustomTimedReminder.ALL_DAYS,
                            onClick = { daysOfWeek = CustomTimedReminder.ALL_DAYS },
                            label = { Text("Daily", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = daysOfWeek == CustomTimedReminder.WEEKDAYS,
                            onClick = { daysOfWeek = CustomTimedReminder.WEEKDAYS },
                            label = { Text("Weekdays", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = daysOfWeek == CustomTimedReminder.WEEKENDS,
                            onClick = { daysOfWeek = CustomTimedReminder.WEEKENDS },
                            label = { Text("Weekends", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    ReminderWeekdaySelectorRow(
                        daysOfWeek = daysOfWeek,
                        onDaysChanged = { daysOfWeek = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = title.trim()
                    if (cleanTitle.isNotBlank()) {
                        onSave(
                            CustomTimedReminder(
                                id = initialReminder?.id ?: java.util.UUID.randomUUID().toString(),
                                category = category,
                                title = cleanTitle,
                                note = note.trim(),
                                hour = hour,
                                minute = minute,
                                daysOfWeek = daysOfWeek.ifEmpty { CustomTimedReminder.ALL_DAYS },
                                enabled = initialReminder?.enabled ?: true,
                                slotId = initialReminder?.slotId ?: 0,
                                linkedHabitId = if (
                                    category == ReminderCategory.SUPPLEMENT &&
                                    initialReminder != null &&
                                    cleanTitle.equals(initialReminder.title.trim(), ignoreCase = true)
                                ) initialReminder.linkedHabitId else null
                            )
                        )
                    }
                },
                enabled = title.trim().isNotBlank(),
                modifier = Modifier.testTag("reminder_dialog_save_button")
            ) {
                Text(if (initialReminder == null) "Save Reminder" else "Update Reminder")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ReminderWeekdaySelectorRow(
    daysOfWeek: Set<Int>,
    onDaysChanged: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth().testTag("reminder_weekday_flow_row"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        (1..7).forEach { isoDay ->
            val selected = isoDay in daysOfWeek
            val fullDayName = isoWeekdayFullName(isoDay)
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .toggleable(
                        value = selected,
                        role = Role.Checkbox,
                        onValueChange = {
                            val next = if (selected && daysOfWeek.size > 1) {
                                daysOfWeek - isoDay
                            } else {
                                daysOfWeek + isoDay
                            }
                            onDaysChanged(next)
                        }
                    )
                    .semantics(mergeDescendants = true) {
                        contentDescription = fullDayName
                    }
                    .testTag("reminder_day_$isoDay"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = fullDayName.take(2),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clearAndSetSemantics {}
                )
            }
        }
    }
}

internal fun isoWeekdayFullName(isoDay: Int): String = when (isoDay) {
    1 -> "Monday"
    2 -> "Tuesday"
    3 -> "Wednesday"
    4 -> "Thursday"
    5 -> "Friday"
    6 -> "Saturday"
    7 -> "Sunday"
    else -> "Day $isoDay"
}

internal fun reminderTimeText(context: android.content.Context, hour: Int, minute: Int): String {
    val calendar = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, hour)
        set(java.util.Calendar.MINUTE, minute)
    }
    return android.text.format.DateFormat.getTimeFormat(context).format(calendar.time)
}

@Composable
private fun use24HourClock(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    var clock24 by remember { mutableStateOf(android.text.format.DateFormat.is24HourFormat(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(context) {
        clock24 = android.text.format.DateFormat.is24HourFormat(context)
        onPauseOrDispose {}
    }
    return clock24
}

@Composable
private fun systemReminderTime(hour: Int, minute: Int): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context, hour, minute, use24HourClock(), androidx.compose.ui.platform.LocalConfiguration.current) {
        reminderTimeText(context, hour, minute)
    }
}
