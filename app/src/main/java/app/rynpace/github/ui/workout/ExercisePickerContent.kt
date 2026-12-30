package app.rynpace.github.ui.workout

import app.rynpace.github.ui.categoryLabel
import app.rynpace.github.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.ExerciseTemplate
import app.rynpace.github.data.local.CustomExerciseEntity
import app.rynpace.github.data.preferences.AvatarGender

/**
 * Single modal navigation owner for picking an exercise and inspecting its 3D form guide.
 * Hoists search query, muscle filter, and LazyListState so returning from a guide restores
 * the exact picker context without stacking a second ModalBottomSheet.
 */
@Composable
internal fun ExercisePickerModalContent(
    customExercises: List<CustomExerciseEntity>,
    avatarGender: AvatarGender,
    onSelectAvatarGender: (AvatarGender) -> Unit,
    onSelectExercise: (ExerciseTemplate) -> Unit,
    onCreateCustomClick: () -> Unit,
    onDismissSheet: () -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    var selectedMuscle by rememberSaveable { mutableStateOf("All") }
    val listState = rememberLazyListState()
    var inspectedTemplate by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    val activeGuide = inspectedTemplate?.let { (name, group) -> ExerciseTemplate(name, group) }
    if (activeGuide != null) {
        ExerciseFormGuideContent(
            exerciseName = activeGuide.name,
            muscleGroup = activeGuide.muscleGroup,
            avatarGender = avatarGender,
            onSelectAvatarGender = onSelectAvatarGender,
            onNavigateBack = { inspectedTemplate = null },
            onDismiss = {
                inspectedTemplate = null
                onDismissSheet()
            }
        )
    } else {
        ExercisePickerSheet(
            customExercises = customExercises,
            search = search,
            onSearchChange = { search = it },
            selectedMuscle = selectedMuscle,
            onSelectMuscle = { selectedMuscle = it },
            listState = listState,
            onSelectExercise = onSelectExercise,
            onCreateCustomClick = onCreateCustomClick,
            onInspectExercise = { template -> inspectedTemplate = template.name to template.muscleGroup }
        )
    }
}

@Composable
private fun ExercisePickerSheet(
    customExercises: List<CustomExerciseEntity>,
    search: String,
    onSearchChange: (String) -> Unit,
    selectedMuscle: String,
    onSelectMuscle: (String) -> Unit,
    listState: LazyListState,
    onSelectExercise: (ExerciseTemplate) -> Unit,
    onCreateCustomClick: () -> Unit,
    onInspectExercise: (ExerciseTemplate) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var selectedEquipment by rememberSaveable { mutableStateOf("All") }
    val richCatalog = remember(context) {
        app.rynpace.github.data.workout.Exercise3DCatalogStore.getAll(context)
    }
    val richByName = remember(richCatalog) {
        richCatalog.associateBy { it.name.lowercase() }
    }
    val combinedCatalog = remember(customExercises, richCatalog) {
        val customTemplates = customExercises.map { ExerciseTemplate(it.name, it.muscleGroup) }
        val baseTemplates = if (richCatalog.isNotEmpty()) {
            richCatalog.map { it.toTemplate() }
        } else {
            guideExercises
        }
        (customTemplates + baseTemplates).distinctBy { it.name.lowercase() }
    }
    val muscleOptions = remember(combinedCatalog) {
        listOf("All") + combinedCatalog.map { it.muscleGroup }.distinct().sorted()
    }
    val equipmentOptions = remember {
        app.rynpace.github.data.workout.Exercise3DCatalogStore.equipmentFilters()
    }
    val resources = androidx.compose.ui.platform.LocalResources.current
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val muscleLabels = remember(muscleOptions, configuration) {
        muscleOptions.associateWith { resources.categoryLabel(it) }
    }
    val filtered = remember(search, selectedMuscle, selectedEquipment, combinedCatalog, richCatalog, customExercises, muscleLabels) {
        if (richCatalog.isNotEmpty()) {
            val matchedCustom = customExercises
                .filter { c ->
                    (selectedMuscle == "All" || c.muscleGroup.equals(selectedMuscle, ignoreCase = true)) &&
                        (selectedEquipment == "All" || c.equipment.equals(selectedEquipment, ignoreCase = true)) &&
                        (search.isBlank() || c.name.contains(search.trim(), ignoreCase = true) || c.muscleGroup.contains(search.trim(), ignoreCase = true))
                }
                .map { ExerciseTemplate(it.name, it.muscleGroup) }
            val matchedBuiltIn = app.rynpace.github.data.workout.Exercise3DCatalogStore.search(
                context = context,
                query = search,
                muscleGroup = selectedMuscle,
                equipment = selectedEquipment,
            ).map { it.toTemplate() }
            (matchedCustom + matchedBuiltIn).distinctBy { it.name.lowercase() }
        } else {
            combinedCatalog.filter { item ->
                val matchesMuscle = selectedMuscle == "All" ||
                    item.muscleGroup.equals(selectedMuscle, ignoreCase = true)
                val matchesQuery = search.isBlank() ||
                    item.name.contains(search, ignoreCase = true) ||
                    item.muscleGroup.contains(search, ignoreCase = true) ||
                    muscleLabels[item.muscleGroup].orEmpty().contains(search, ignoreCase = true)
                matchesMuscle && matchesQuery
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp)
            .testTag("exercise_picker_sheet_content"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.ui_add_exercise), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = stringResource(R.string.tr_library_count, filtered.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = onCreateCustomClick,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("picker_new_custom_exercise_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.ui_new_custom))
            }
        }
        OutlinedTextField(
            value = search,
            onValueChange = onSearchChange,
            placeholder = { Text(stringResource(R.string.ui_search_built_in_or_custom_exercises)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exercise_search_input"),
            shape = RoundedCornerShape(14.dp)
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(muscleOptions) { muscle ->
                FilterChip(
                    selected = selectedMuscle == muscle,
                    onClick = { onSelectMuscle(muscle) },
                    label = { Text(categoryLabel(muscle), style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("picker_muscle_${muscle.lowercase().replace(" ", "_")}")
                )
            }
        }

        if (richCatalog.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(equipmentOptions) { eq ->
                    FilterChip(
                        selected = selectedEquipment == eq,
                        onClick = { selectedEquipment = eq },
                        label = { Text(categoryLabel(eq), style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("picker_equipment_${eq.lowercase().replace(" ", "_")}")
                    )
                }
            }
        }

        if (search.isNotBlank() && filtered.none { it.name.equals(search.trim(), ignoreCase = true) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.feature_quick_add, search.trim()), style = MaterialTheme.typography.titleSmall)
                Button(
                    onClick = { onSelectExercise(ExerciseTemplate(search.trim(), "Full Body")) },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(stringResource(R.string.ui_add_now))
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .height(360.dp)
                .testTag("exercise_picker_list"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.name }) { template ->
                val isCustom = customExercises.any { it.name.equals(template.name, ignoreCase = true) }
                val rich = richByName[template.name.lowercase()]
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectExercise(template) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(
                        1.dp,
                        if (isCustom) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (rich != null) {
                            Exercise3DBadgeThumbnail(
                                muscleGroup = rich.muscleGroup,
                                bundledOffline = rich.bundledOffline,
                                modifier = Modifier.size(42.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(template.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = when {
                                    isCustom -> stringResource(R.string.tracking_custom_group, categoryLabel(template.muscleGroup))
                                    rich != null -> stringResource(
                                        R.string.tr_3d_exercise_meta,
                                        rich.primaryMuscle,
                                        rich.equipment,
                                        rich.difficulty
                                    )
                                    else -> categoryLabel(template.muscleGroup)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onInspectExercise(template) },
                            modifier = Modifier.testTag(
                                "inspect_exercise_${template.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayCircleOutline,
                                contentDescription = stringResource(R.string.a11y_form_muscle_guide_for, template.name),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.a11y_add, template.name),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CreateCustomExerciseDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, muscleGroup: String, equipment: String, notes: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var muscleGroup by remember { mutableStateOf("Chest") }
    var equipment by remember { mutableStateOf("Dumbbell") }
    var notes by remember { mutableStateOf("") }
    val equipmentOptions = listOf("Barbell", "Dumbbell", "Machine", "Cable", "Bodyweight", "Kettlebell")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ui_create_custom_exercise)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.ui_exercise_name)) },
                    placeholder = { Text(stringResource(R.string.ui_e_g_landmine_press)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_exercise_name_input")
                )
                Text(stringResource(R.string.ui_target_muscle), style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(CoreMetricDomain.muscleGroupsTracked) { group ->
                        FilterChip(
                            selected = muscleGroup == group,
                            onClick = { muscleGroup = group },
                            label = { Text(categoryLabel(group)) }
                        )
                    }
                }
                Text(stringResource(R.string.ui_equipment), style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(equipmentOptions) { eq ->
                        FilterChip(
                            selected = equipment == eq,
                            onClick = { equipment = eq },
                            label = { Text(categoryLabel(eq)) }
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.ui_form_cues_notes_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, muscleGroup, equipment, notes) },
                enabled = name.trim().length >= 2,
                modifier = Modifier.testTag("save_custom_exercise_button")
            ) {
                Text(stringResource(R.string.ui_save_exercise))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
        }
    )
}
