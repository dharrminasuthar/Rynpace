package app.rynpace.github.ui.workout

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.SwapHoriz
import app.rynpace.github.ui.components.FitnessTerm
import app.rynpace.github.ui.components.GlossaryTermHelpButton
import app.rynpace.github.R
import app.rynpace.github.data.PainSwapSuggestion
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HydrationSky
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import app.rynpace.github.ui.theme.ProteinEmerald

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun ActiveExerciseCard(
    simple: Boolean,
    onSimpleModeChange: (Boolean) -> Unit,
    exercise: DraftExercise,
    supersetPartners: List<String>,
    painSwap: PainSwapSuggestion?,
    weightUnitLabel: String,
    showCoachingHints: Boolean,
    onShowGuide: () -> Unit,
    onSwapExercise: (String, String) -> Unit,
    onCycleSuperset: () -> Unit,
    onApplyOverload: () -> Unit,
    onGenerateWarmups: () -> Unit,
    onRemoveExercise: () -> Unit,
    onAddSet: () -> Unit,
    onUpdateSet: (Long, String?, String?) -> Unit,
    onCycleSetType: (Long) -> Unit,
    onOpenSetTypePicker: ((Long) -> Unit)? = null,
    onUpdateSetRpe: (Long, String) -> Unit,
    onToggleComplete: (Long) -> Unit,
    onRemoveSet: (Long) -> Unit
) {
    val supersetColor = when (exercise.supersetGroup) {
        "A" -> MaterialTheme.colorScheme.primary
        "B" -> ProteinEmerald
        "C" -> CarbsAmber
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (exercise.supersetGroup != null) 2.dp else 1.dp,
            color = supersetColor
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = exercise.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        exercise.supersetGroup?.let { ss ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = supersetColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = stringResource(R.string.feature_superset_key, ss),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = supersetColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = exercise.muscleGroup,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!simple || exercise.supersetGroup != null) IconButton(
                    onClick = onCycleSuperset,
                    modifier = Modifier.testTag("superset_toggle_${exercise.localId}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = stringResource(R.string.a11y_cycle_superset_group_for, exercise.name),
                        tint = if (exercise.supersetGroup != null) supersetColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onRemoveExercise) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.a11y_remove_exercise),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onShowGuide,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("active_guide_${exercise.localId}")
                ) {
                    Icon(Icons.Default.PlayCircleOutline, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.ux_guide), maxLines = 1)
                }
                if (exercise.sets.any { !it.completed }) {
                    TextButton(
                        onClick = { onSwapExercise("", "") },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("swap_${exercise.localId}")
                    ) {
                        Icon(Icons.Default.SwapHoriz, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.tr_swap), maxLines = 1)
                    }
                }
                TextButton(
                    onClick = { onSimpleModeChange(!simple) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("change_set_mode_${exercise.localId}")
                ) {
                    Text(
                        text = if (simple) stringResource(R.string.feature_choice_show_set_types_and_effort) else stringResource(R.string.feature_choice_use_simple_set_entry),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!simple) {
                    GlossaryTermHelpButton(
                        term = FitnessTerm.RPE,
                        testTagOverride = "workout_glossary_help_rpe_${exercise.localId}"
                    )
                }
            }

            exercise.supersetGroup?.let { ss ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = supersetColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, supersetColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = supersetColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (supersetPartners.isNotEmpty()) {
                                stringResource(R.string.feature_superset_ready, ss, supersetPartners.joinToString(", "))
                            } else {
                                stringResource(R.string.feature_superset_wait, ss)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = supersetColor
                        )
                    }
                }
            }

            val extendedColors = app.rynpace.github.ui.theme.RynpaceTheme.colors
            painSwap?.let { swap ->
                val warnColor = extendedColors.carbsInk
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = warnColor.copy(alpha = 0.13f),
                    border = BorderStroke(1.dp, warnColor.copy(alpha = 0.42f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pain_swap_banner_${exercise.localId}")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Healing,
                                contentDescription = null,
                                tint = warnColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = swap.warningTitle,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = warnColor
                            )
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(swap.saferAlternatives.indices.toList()) { idx ->
                                val (altName, altMuscle) = swap.saferAlternatives[idx]
                                Surface(
                                    onClick = { onSwapExercise(altName, altMuscle) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, warnColor.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("pain_swap_chip_${exercise.localId}_$idx")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.SwapHoriz,
                                            contentDescription = null,
                                            tint = warnColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = altName,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.feature_prehab_hint, swap.preHabRoutineTitle, swap.preHabSteps.firstOrNull().orEmpty()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (showCoachingHints) {
                exercise.overloadHint?.let { hint ->
                    val overloadColor = extendedColors.proteinInk
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = overloadColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, overloadColor.copy(alpha = 0.30f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                                contentDescription = null,
                                tint = overloadColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.labelSmall,
                                color = overloadColor,
                                modifier = Modifier.weight(1f)
                            )
                            if (exercise.targetWeightDisplay != null) {
                                Surface(
                                    onClick = onApplyOverload,
                                    shape = RoundedCornerShape(8.dp),
                                    color = overloadColor,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("apply_overload_${exercise.localId}")
                                ) {
                                    Text(
                                        text = stringResource(R.string.ui_apply),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = extendedColors.onProteinFill,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val densityFontScale = LocalDensity.current.fontScale
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val useCompactTwoLine = maxWidth < 400.dp || densityFontScale >= 1.3f
                val stackInputs = densityFontScale >= 1.3f || maxWidth < 280.dp

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!stackInputs) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.ui_set_caps),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier.width(if (simple) 36.dp else 48.dp)
                            )
                            Text(
                                text = weightUnitLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier.weight(1.15f)
                            )
                            Text(
                                text = stringResource(R.string.ui_reps_caps),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 1,
                                modifier = Modifier.weight(0.85f)
                            )
                            if (!simple) {
                                Text(
                                    text = stringResource(R.string.feature_choice_rpe),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.width(48.dp)
                                )
                            }
                            Spacer(Modifier.width(99.dp))
                        }
                    }

                    exercise.sets.forEachIndexed { idx, set ->
                        // Keep selection and composition across a trip to Fuel. Draft text and units
                        // are still owned by WorkoutViewModel, including conversions on resume.
                        var weightEdit by rememberSaveable(set.localId, stateSaver = TextFieldValue.Saver) {
                            mutableStateOf(TextFieldValue(set.weightKg))
                        }
                        var repsEdit by rememberSaveable(set.localId, stateSaver = TextFieldValue.Saver) {
                            mutableStateOf(TextFieldValue(set.reps))
                        }
                        val changeWeight: (TextFieldValue) -> Unit = {
                            weightEdit = it
                            if (it.text != set.weightKg) onUpdateSet(set.localId, it.text, null)
                        }
                        val changeReps: (TextFieldValue) -> Unit = {
                            repsEdit = it
                            val digits = it.text.filter { ch -> ch.isDigit() }
                            if (digits != set.reps) onUpdateSet(set.localId, null, digits)
                        }
                        var showRpeMenu by remember(set.localId) { mutableStateOf(false) }
                        val (badgeText, badgeBg, badgeFg) = when (set.setType) {
                            "WARMUP" -> Triple("W", extendedColors.carbsInk.copy(alpha = 0.16f), extendedColors.carbsInk)
                            "DROP" -> Triple("D", extendedColors.hydrationInk.copy(alpha = 0.16f), extendedColors.hydrationInk)
                            "FAILURE" -> Triple("F", extendedColors.fatInk.copy(alpha = 0.16f), extendedColors.fatInk)
                            else -> Triple("${idx + 1}", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface)
                        }
                        val hasUnconvertedOriginalUnit = set.weightKg.isNotBlank() &&
                            !set.inputUnit.label.equals(weightUnitLabel, ignoreCase = true)

                        val identity = stringResource(R.string.set_identity, exercise.name, idx + 1)
                        val unit = if (hasUnconvertedOriginalUnit) set.inputUnit.label else weightUnitLabel
                        val spokenUnit = stringResource(if (unit.equals("kg", ignoreCase = true)) R.string.unit_kilograms_spoken else R.string.unit_pounds_spoken)
                        val weightLabel = stringResource(R.string.set_measure_weight, identity, spokenUnit)
                        val repLabel = stringResource(R.string.set_measure_reps, identity)
                        val typeLabel = stringResource(R.string.set_measure_type, identity)
                        val changeType = stringResource(R.string.set_change_kind)
                        val typeName = stringResource(when (set.setType) {
                            "WARMUP" -> R.string.kind_warmup
                            "DROP" -> R.string.kind_drop
                            "FAILURE" -> R.string.kind_failure
                            else -> R.string.kind_normal
                        })
                        val effortLabel = stringResource(R.string.set_measure_effort, identity,
                            set.rpe.ifBlank { stringResource(R.string.effort_unset) })
                        val doneLabel = stringResource(R.string.set_measure_done, identity)
                        val doneSemantics = Modifier.semantics {
                            contentDescription = doneLabel
                            role = Role.Checkbox
                            toggleableState = ToggleableState(set.completed)
                        }
                        if (simple && (set.rpe.isNotBlank() || set.setType != "NORMAL")) {
                            Text(if (set.rpe.isNotBlank()) {
                            stringResource(R.string.feature_set_type_with_effort, idx + 1, typeName, set.rpe)
                        } else stringResource(R.string.feature_set_type, idx + 1, typeName),
                                style = MaterialTheme.typography.labelMedium)
                        }
                        if (useCompactTwoLine && !stackInputs) {
                            // Fast mid-set single-row tabular layout on standard phones (~58dp per set, #262)
                            val reducedMotion = app.rynpace.github.ui.theme.RynpaceTheme.reducedMotion
                            val rowBg by androidx.compose.animation.animateColorAsState(
                                targetValue = if (set.completed) extendedColors.proteinInk.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
                                animationSpec = androidx.compose.animation.core.tween(if (reducedMotion) 0 else 180)
                            )
                            val rowBorder by androidx.compose.animation.animateColorAsState(
                                targetValue = if (set.completed) extendedColors.proteinInk.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
                                animationSpec = androidx.compose.animation.core.tween(if (reducedMotion) 0 else 180)
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = rowBg,
                                border = BorderStroke(1.dp, rowBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("compact_set_row_${set.localId}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    if (simple) {
                                        Text(
                                            text = stringResource(R.string.feature_set_number, idx + 1),
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            maxLines = 1,
                                            modifier = Modifier.width(36.dp)
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .width(36.dp)
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(badgeBg)
                                                .semantics { contentDescription = typeLabel; stateDescription = typeName }
                                                .combinedClickable(
                                                    onClickLabel = changeType,
                                                    role = Role.Button,
                                                    onClick = { onCycleSetType(set.localId) },
                                                    onLongClick = { onOpenSetTypePicker?.invoke(set.localId) }
                                                )
                                                .testTag("set_type_badge_${set.localId}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = badgeText, modifier = Modifier.clearAndSetSemantics {},
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = badgeFg
                                            )
                                        }
                                    }
                                    CompactSetNumberField(
                                        value = weightEdit.copy(text = set.weightKg),
                                        onValueChange = changeWeight,
                                        keyboardType = KeyboardType.Decimal,
                                        suffixText = if (hasUnconvertedOriginalUnit) set.inputUnit.label else null,
                                        modifier = Modifier
                                            .weight(1.15f)
                                            .semantics { contentDescription = weightLabel }
                                            .testTag("set_weight_input_${set.localId}")
                                    )
                                    CompactSetNumberField(
                                        value = repsEdit.copy(text = set.reps),
                                        onValueChange = changeReps,
                                        keyboardType = KeyboardType.Number,
                                        suffixText = null,
                                        modifier = Modifier
                                            .weight(0.85f)
                                            .semantics { contentDescription = repLabel }
                                            .testTag("set_reps_input_${set.localId}")
                                    )
                                    if (!simple) Box {
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .width(38.dp)
                                                .heightIn(min = 48.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    if (set.rpe.isNotBlank()) MaterialTheme.colorScheme.primaryContainer
                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                                )
                                                .clickable { showRpeMenu = true }
                                                .semantics { contentDescription = effortLabel }.testTag("set_rpe_button_${set.localId}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (set.rpe.isNotBlank()) stringResource(R.string.feature_compact_effort, set.rpe) else stringResource(R.string.feature_choice_rpe),
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (set.rpe.isNotBlank()) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showRpeMenu,
                                            onDismissRequest = { showRpeMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.ui_clear_rpe_optional)) },
                                                onClick = {
                                                    onUpdateSetRpe(set.localId, "")
                                                    showRpeMenu = false
                                                }
                                            )
                                            listOf(
                                                "6" to "4 RIR",
                                                "6.5" to "3–4 RIR",
                                                "7" to "3 RIR",
                                                "7.5" to "2–3 RIR",
                                                "8" to "2 RIR",
                                                "8.5" to "1–2 RIR",
                                                "9" to "1 RIR",
                                                "9.5" to "0–1 RIR",
                                                "10" to "Max"
                                            ).forEach { (value, rirLabel) ->
                                                DropdownMenuItem(
                                                    text = {
                                                        val effort = stringResource(R.string.a11y_effort, value, rirLabel.replace("RIR", stringResource(R.string.a11y_rir)))
                                                        Text(stringResource(R.string.ui_rpe_value, value, rirLabel), modifier = Modifier.semantics { contentDescription = effort })
                                                    },
                                                    onClick = {
                                                        onUpdateSetRpe(set.localId, value)
                                                        showRpeMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = { onToggleComplete(set.localId) },
                                        modifier = Modifier.size(48.dp).then(doneSemantics).testTag("set_complete_button_${set.localId}")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (set.completed) extendedColors.proteinInk else MaterialTheme.colorScheme.surfaceVariant
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = if (set.completed) extendedColors.onProteinFill else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onRemoveSet(set.localId) },
                                        enabled = exercise.sets.size > 1,
                                        modifier = Modifier.size(48.dp).testTag("set_delete_button_${set.localId}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = stringResource(R.string.set_delete_named, identity),
                                            tint = if (exercise.sets.size > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        } else if (useCompactTwoLine) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                                border = BorderStroke(
                                    1.dp,
                                    if (set.completed) extendedColors.proteinInk.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("compact_set_row_${set.localId}")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        if (simple) {
                                            Text(stringResource(R.string.feature_set_number, idx + 1))
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(badgeBg)
                                                    .semantics { contentDescription = typeLabel; stateDescription = typeName }
                                                    .combinedClickable(
                                                    onClickLabel = changeType,
                                                    role = Role.Button,
                                                    onClick = { onCycleSetType(set.localId) },
                                                    onLongClick = { onOpenSetTypePicker?.invoke(set.localId) }
                                                )
                                                    .testTag("set_type_badge_${set.localId}"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = badgeText,
                                                    modifier = Modifier.clearAndSetSemantics {},
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                    color = badgeFg
                                                )
                                            }
                                        }

                                        if (!simple) {
                                            Box {
                                                Surface(
                                                    onClick = { showRpeMenu = true },
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (set.rpe.isNotBlank()) MaterialTheme.colorScheme.primaryContainer
                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                                    modifier = Modifier
                                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                                        .semantics { contentDescription = effortLabel }
                                                        .testTag("set_rpe_button_${set.localId}")
                                                ) {
                                                    Box(
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = if (set.rpe.isNotBlank()) stringResource(R.string.feature_selected_effort, set.rpe)
                                                            else stringResource(R.string.feature_choice_rpe_opt),
                                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                            color = if (set.rpe.isNotBlank()) MaterialTheme.colorScheme.onPrimaryContainer
                                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                                DropdownMenu(
                                                    expanded = showRpeMenu,
                                                    onDismissRequest = { showRpeMenu = false }
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text(stringResource(R.string.ui_clear_rpe_optional)) },
                                                        onClick = {
                                                            onUpdateSetRpe(set.localId, "")
                                                            showRpeMenu = false
                                                        }
                                                    )
                                                    listOf(
                                                        "6" to "4 RIR",
                                                        "6.5" to "3–4 RIR",
                                                        "7" to "3 RIR",
                                                        "7.5" to "2–3 RIR",
                                                        "8" to "2 RIR",
                                                        "8.5" to "1–2 RIR",
                                                        "9" to "1 RIR",
                                                        "9.5" to "0–1 RIR",
                                                        "10" to "Max"
                                                    ).forEach { (value, rirLabel) ->
                                                        DropdownMenuItem(
                                                            text = {
                                                                val effort = stringResource(R.string.a11y_effort, value, rirLabel.replace("RIR", stringResource(R.string.a11y_rir)))
                                                                Text(stringResource(R.string.ui_rpe_value, value, rirLabel), modifier = Modifier.semantics { contentDescription = effort })
                                                            },
                                                            onClick = {
                                                                onUpdateSetRpe(set.localId, value)
                                                                showRpeMenu = false
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = weightEdit.copy(text = set.weightKg),
                                        onValueChange = changeWeight,
                                        label = { Text(weightUnitLabel, maxLines = 1) },
                                        singleLine = true,
                                        suffix = if (hasUnconvertedOriginalUnit) {
                                            {
                                                Text(
                                                    text = set.inputUnit.label,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        } else null,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 64.dp)
                                            .semantics { contentDescription = weightLabel }
                                            .testTag("set_weight_input_${set.localId}"),
                                        shape = RoundedCornerShape(10.dp)
                                    )

                                    OutlinedTextField(
                                        value = repsEdit.copy(text = set.reps),
                                        onValueChange = changeReps,
                                        label = { Text(stringResource(R.string.ui_reps), maxLines = 1) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 64.dp)
                                            .semantics { contentDescription = repLabel }
                                            .testTag("set_reps_input_${set.localId}"),
                                        shape = RoundedCornerShape(10.dp)
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = { onToggleComplete(set.localId) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .then(doneSemantics)
                                                .testTag("set_complete_button_${set.localId}"),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                                                containerColor = if (set.completed) extendedColors.proteinInk else MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = if (set.completed) extendedColors.onProteinFill else MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            contentPadding = PaddingValues(horizontal = 12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                if (set.completed) stringResource(R.string.feature_choice_done)
                                                else stringResource(R.string.feature_choice_complete),
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                        IconButton(
                                            onClick = { onRemoveSet(set.localId) },
                                            enabled = exercise.sets.size > 1,
                                            modifier = Modifier.size(48.dp).testTag("set_delete_button_${set.localId}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = stringResource(R.string.set_delete_named, identity),
                                                tint = if (exercise.sets.size > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("expanded_set_row_${set.localId}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (simple) Text(stringResource(R.string.feature_set_number, idx + 1)) else Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(badgeBg)
                                        .semantics { contentDescription = typeLabel; stateDescription = typeName }
                                            .combinedClickable(
                                                    onClickLabel = changeType,
                                                    role = Role.Button,
                                                    onClick = { onCycleSetType(set.localId) },
                                                    onLongClick = { onOpenSetTypePicker?.invoke(set.localId) }
                                                )
                                        .testTag("set_type_badge_${set.localId}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = badgeText, modifier = Modifier.clearAndSetSemantics {},
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = badgeFg
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                OutlinedTextField(
                                    value = weightEdit.copy(text = set.weightKg),
                                    onValueChange = changeWeight,
                                    singleLine = true,
                                    suffix = if (hasUnconvertedOriginalUnit) {
                                        {
                                            Text(
                                                text = set.inputUnit.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics { contentDescription = weightLabel }.testTag("set_weight_input_${set.localId}"),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                OutlinedTextField(
                                    value = repsEdit.copy(text = set.reps),
                                    onValueChange = changeReps,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(0.85f)
                                        .semantics { contentDescription = repLabel }.testTag("set_reps_input_${set.localId}"),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                if (!simple) Box {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .width(48.dp)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (set.rpe.isNotBlank()) MaterialTheme.colorScheme.primaryContainer
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                            )
                                            .clickable { showRpeMenu = true }
                                            .semantics { contentDescription = effortLabel }.testTag("set_rpe_button_${set.localId}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (set.rpe.isNotBlank()) stringResource(R.string.feature_compact_effort, set.rpe) else stringResource(R.string.feature_choice_rpe),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (set.rpe.isNotBlank()) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showRpeMenu,
                                        onDismissRequest = { showRpeMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.ui_clear_rpe_optional)) },
                                            onClick = {
                                                onUpdateSetRpe(set.localId, "")
                                                showRpeMenu = false
                                            }
                                        )
                                        listOf(
                                            "6" to "4 RIR",
                                            "6.5" to "3–4 RIR",
                                            "7" to "3 RIR",
                                            "7.5" to "2–3 RIR",
                                            "8" to "2 RIR",
                                            "8.5" to "1–2 RIR",
                                            "9" to "1 RIR",
                                            "9.5" to "0–1 RIR",
                                            "10" to "Max"
                                        ).forEach { (value, rirLabel) ->
                                            DropdownMenuItem(
                                                text = {
                                                    val effort = stringResource(R.string.a11y_effort, value, rirLabel.replace("RIR", stringResource(R.string.a11y_rir)))
                                                    Text(stringResource(R.string.ui_rpe_value, value, rirLabel), modifier = Modifier.semantics { contentDescription = effort })
                                                },
                                                onClick = {
                                                    onUpdateSetRpe(set.localId, value)
                                                    showRpeMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { onToggleComplete(set.localId) },
                                    modifier = Modifier.size(48.dp).then(doneSemantics).testTag("set_complete_button_${set.localId}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (set.completed) extendedColors.proteinInk
                                                else MaterialTheme.colorScheme.surfaceVariant
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (set.completed) Icons.Default.Check else Icons.Outlined.RadioButtonUnchecked,
                                            contentDescription = null,
                                            tint = if (set.completed) extendedColors.onProteinFill else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onRemoveSet(set.localId) },
                                    enabled = exercise.sets.size > 1,
                                    modifier = Modifier.size(48.dp).testTag("set_delete_button_${set.localId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = stringResource(R.string.set_delete_named, identity),
                                        tint = if (exercise.sets.size > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onGenerateWarmups,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("generate_warmups_${exercise.localId}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(stringResource(R.string.ui_warm_up_ramp), style = MaterialTheme.typography.labelMedium)
                }
                FilledTonalButton(
                    onClick = onAddSet,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.add_set))
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CompactSetNumberField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    keyboardType: KeyboardType,
    suffixText: String?,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors()
    val textStyle = MaterialTheme.typography.bodyMedium.copy(
        fontFamily = app.rynpace.github.ui.theme.TelemetryMonoFontFamily,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
    androidx.compose.foundation.text.BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        interactionSource = interactionSource,
        modifier = modifier.heightIn(min = 48.dp)
    ) { innerTextField ->
        androidx.compose.material3.OutlinedTextFieldDefaults.DecorationBox(
            value = value.text,
            innerTextField = innerTextField,
            enabled = true,
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
            interactionSource = interactionSource,
            suffix = suffixText?.let { label ->
                {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
            container = {
                androidx.compose.material3.OutlinedTextFieldDefaults.Container(
                    enabled = true,
                    isError = false,
                    interactionSource = interactionSource,
                    colors = colors,
                    shape = RoundedCornerShape(10.dp)
                )
            }
        )
    }
}

