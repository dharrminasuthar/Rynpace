package app.rynpace.github.ui.settings

import androidx.compose.ui.platform.LocalContext
import app.rynpace.github.R
import app.rynpace.github.data.platform.BackupRehearsal
import app.rynpace.github.data.platform.RehearsalSpaceError
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.CsvColumnMappingOverride
import app.rynpace.github.data.CsvDateOrder
import app.rynpace.github.data.CsvDuplicateHandling
import app.rynpace.github.data.CsvTypedPreview
import app.rynpace.github.data.CsvWeightUnitAssumption
import app.rynpace.github.data.platform.BackupRestoreDiff
import app.rynpace.github.data.platform.FullBackupInspection
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import java.util.Date

/**
 * Audit 12: Typed CSV migration preview dialog with mapped headers, unit & date-order controls,
 * interactive mapping overrides, reconciled row totals, and row-level rejection explanations.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TypedCsvImportReviewDialog(
    preview: CsvTypedPreview,
    isImporting: Boolean,
    onRecomputePreview: (
        mapping: CsvColumnMappingOverride,
        weightUnit: CsvWeightUnitAssumption,
        dateOrder: CsvDateOrder
    ) -> Unit,
    onConfirmCommit: (CsvDuplicateHandling) -> Unit,
    onDismiss: () -> Unit
) {
    val contextLabels = androidx.compose.ui.platform.LocalResources.current
    var selectedHandling by remember(preview) { mutableStateOf(CsvDuplicateHandling.SKIP_DUPLICATES) }
    var currentMapping by remember(preview) { mutableStateOf(preview.mappingUsed) }
    var currentWeightUnit by remember(preview) { mutableStateOf(preview.weightUnitUsed) }
    var currentDateOrder by remember(preview) { mutableStateOf(preview.dateOrderUsed) }
    var durationOverrideText by remember(preview) {
        mutableStateOf(preview.mappingUsed.durationOverrideMinutes?.toString().orEmpty())
    }

    fun items(count: Int) = contextLabels.getQuantityString(
        if (preview.isWorkouts) R.plurals.settings_ui_workouts else R.plurals.settings_ui_entries, count, count
    )
    val canImportNow = if (selectedHandling == CsvDuplicateHandling.SKIP_DUPLICATES) {
        preview.canCommitSkippingDuplicates
    } else {
        preview.canCommitAll
    }

    AlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        modifier = Modifier.testTag("csv_typed_preview_dialog"),
        title = {
            Text(if (preview.isWorkouts) contextLabels.getString(R.string.settings_ui_preview_workout_csv_import) else contextLabels.getString(R.string.settings_ui_preview_nutrition_csv_import))
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = contextLabels.getString(R.string.settings_ui_format, preview.sourceFormat),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                // Reconciled Totals Summary
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = contextLabels.getString(R.string.settings_ui_total_source_rows, preview.totalDataRows),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("csv_preview_total_rows")
                        )
                        Text(
                            text = contextLabels.getString(R.string.settings_ui_accepted_new_rows, preview.acceptedRowCount, items(preview.newSessionsOrDays)),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("csv_review_new_count")
                        )
                        Text(
                            text = contextLabels.getString(R.string.settings_ui_confirmed_duplicate_rows, preview.duplicateRowCount, items(preview.duplicateSessionsOrItems)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (preview.duplicateRowCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("csv_review_duplicate_count")
                        )
                        Text(
                            text = contextLabels.getString(R.string.settings_ui_rejected_skipped_rows, preview.rejectedRowCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (preview.rejectedRowCount > 0) FatRose else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("csv_review_rejected_count")
                        )
                        if (preview.uncertainMatchCount > 0) {
                            Text(
                                text = contextLabels.getString(R.string.settings_ui_partial_matches_needing_review, preview.uncertainMatchCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = CarbsAmber,
                                modifier = Modifier.testTag("csv_review_uncertain_count")
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            text = contextLabels.getString(R.string.settings_ui_assumed_weight_unit, preview.assumedWeightUnit),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.testTag("csv_preview_assumed_unit")
                        )
                        Text(
                            text = contextLabels.getString(R.string.settings_ui_date_format, preview.detectedDateFormat),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.testTag("csv_preview_date_format")
                        )
                        if (preview.isWorkouts && !preview.durationSummaryNote.isNullOrBlank()) {
                            Text(
                                text = contextLabels.getString(R.string.settings_ui_duration_source, preview.durationSummaryNote),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("csv_preview_duration_summary")
                            )
                        }
                    }
                }

                // Mapped Headers + Interactive Mapping Correction
                if (preview.availableHeaders.isNotEmpty()) {
                    Text(
                        text = contextLabels.getString(R.string.settings_ui_mapped_columns_tap_to_correct),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (preview.isWorkouts) {
                        ColumnMappingDropdownRow(
                            fieldLabel = contextLabels.getString(R.string.settings_ui_date),
                            currentHeader = preview.mappedColumns["Date"],
                            availableHeaders = preview.availableHeaders,
                            testTag = "csv_map_date_dropdown",
                            onSelect = { header ->
                                val next = currentMapping.copy(dateColumn = header)
                                currentMapping = next
                                onRecomputePreview(next, currentWeightUnit, currentDateOrder)
                            }
                        )
                        ColumnMappingDropdownRow(
                            fieldLabel = contextLabels.getString(R.string.settings_ui_exercise),
                            currentHeader = preview.mappedColumns["Exercise"],
                            availableHeaders = preview.availableHeaders,
                            testTag = "csv_map_exercise_dropdown",
                            onSelect = { header ->
                                val next = currentMapping.copy(exerciseColumn = header)
                                currentMapping = next
                                onRecomputePreview(next, currentWeightUnit, currentDateOrder)
                            }
                        )
                        ColumnMappingDropdownRow(
                            fieldLabel = contextLabels.getString(R.string.settings_ui_weight),
                            currentHeader = preview.mappedColumns["Weight"],
                            availableHeaders = preview.availableHeaders,
                            testTag = "csv_map_weight_dropdown",
                            onSelect = { header ->
                                val next = currentMapping.copy(weightColumn = header)
                                currentMapping = next
                                onRecomputePreview(next, currentWeightUnit, currentDateOrder)
                            }
                        )
                        ColumnMappingDropdownRow(
                            fieldLabel = contextLabels.getString(R.string.settings_ui_reps),
                            currentHeader = preview.mappedColumns["Reps"],
                            availableHeaders = preview.availableHeaders,
                            testTag = "csv_map_reps_dropdown",
                            onSelect = { header ->
                                val next = currentMapping.copy(repsColumn = header)
                                currentMapping = next
                                onRecomputePreview(next, currentWeightUnit, currentDateOrder)
                            }
                        )
                        ColumnMappingDropdownRow(
                            fieldLabel = contextLabels.getString(R.string.settings_ui_duration),
                            currentHeader = preview.mappedColumns["Duration"],
                            availableHeaders = preview.availableHeaders,
                            testTag = "csv_map_duration_dropdown",
                            onSelect = { header ->
                                val next = currentMapping.copy(durationColumn = header)
                                currentMapping = next
                                onRecomputePreview(next, currentWeightUnit, currentDateOrder)
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = durationOverrideText,
                                onValueChange = { input ->
                                    durationOverrideText = input.filter { it.isDigit() }.take(4)
                                },
                                label = { Text(contextLabels.getString(R.string.settings_ui_override_duration_min)) },
                                placeholder = { Text(contextLabels.getString(R.string.settings_ui_optional)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("csv_duration_override_input")
                            )
                            OutlinedButton(
                                onClick = {
                                    val mins = durationOverrideText.toIntOrNull()?.takeIf { it in 1..1440 }
                                    val next = currentMapping.copy(durationOverrideMinutes = mins)
                                    currentMapping = next
                                    onRecomputePreview(next, currentWeightUnit, currentDateOrder)
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("csv_duration_override_apply")
                            ) {
                                Text(contextLabels.getString(R.string.settings_ui_apply))
                            }
                        }

                        Text(
                            text = contextLabels.getString(R.string.settings_ui_weight_unit_override),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CsvWeightUnitAssumption.entries.forEach { option ->
                                FilterChip(
                                    selected = currentWeightUnit == option,
                                    onClick = {
                                        currentWeightUnit = option
                                        onRecomputePreview(currentMapping, option, currentDateOrder)
                                    },
                                    label = { Text(contextLabels.getString(option.labelRes())) },
                                    modifier = Modifier.testTag("csv_unit_chip_${option.name.lowercase()}")
                                )
                            }
                        }
                    } else {
                        ColumnMappingDropdownRow(
                            fieldLabel = contextLabels.getString(R.string.settings_ui_date),
                            currentHeader = preview.mappedColumns["Date"],
                            availableHeaders = preview.availableHeaders,
                            testTag = "csv_map_date_dropdown",
                            onSelect = { header ->
                                val next = currentMapping.copy(dateColumn = header)
                                currentMapping = next
                                onRecomputePreview(next, currentWeightUnit, currentDateOrder)
                            }
                        )
                        ColumnMappingDropdownRow(
                            fieldLabel = contextLabels.getString(R.string.settings_ui_food_name),
                            currentHeader = preview.mappedColumns["Food Name"],
                            availableHeaders = preview.availableHeaders,
                            testTag = "csv_map_food_dropdown",
                            onSelect = { header ->
                                val next = currentMapping.copy(foodNameColumn = header)
                                currentMapping = next
                                onRecomputePreview(next, currentWeightUnit, currentDateOrder)
                            }
                        )
                        ColumnMappingDropdownRow(
                            fieldLabel = contextLabels.getString(R.string.settings_ui_calories),
                            currentHeader = preview.mappedColumns["Calories"],
                            availableHeaders = preview.availableHeaders,
                            testTag = "csv_map_calories_dropdown",
                            onSelect = { header ->
                                val next = currentMapping.copy(caloriesColumn = header)
                                currentMapping = next
                                onRecomputePreview(next, currentWeightUnit, currentDateOrder)
                            }
                        )
                        ColumnMappingDropdownRow(
                            fieldLabel = contextLabels.getString(R.string.settings_ui_meal),
                            currentHeader = preview.mappedColumns["Meal"],
                            availableHeaders = preview.availableHeaders,
                            testTag = "csv_map_meal_dropdown",
                            onSelect = { header ->
                                val next = currentMapping.copy(mealColumn = header)
                                currentMapping = next
                                onRecomputePreview(next, currentWeightUnit, currentDateOrder)
                            }
                        )
                    }

                    Text(
                        text = contextLabels.getString(R.string.settings_ui_date_order),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            CsvDateOrder.AUTO_REJECT_AMBIGUOUS to contextLabels.getString(R.string.settings_ui_strict_iso),
                            CsvDateOrder.MONTH_FIRST to contextLabels.getString(R.string.settings_ui_mm_dd_yyyy),
                            CsvDateOrder.DAY_FIRST to contextLabels.getString(R.string.settings_ui_dd_mm_yyyy)
                        ).forEach { (order, label) ->
                            FilterChip(
                                selected = currentDateOrder == order,
                                onClick = {
                                    currentDateOrder = order
                                    onRecomputePreview(currentMapping, currentWeightUnit, order)
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("csv_date_order_${order.name.lowercase()}")
                            )
                        }
                    }
                }

                // Warnings
                if (preview.warnings.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CarbsAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CarbsAmber.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = contextLabels.getString(R.string.settings_ui_preview_warnings),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = CarbsAmber
                            )
                            preview.warnings.take(4).forEach { warning ->
                                Text(
                                    text = contextLabels.getString(R.string.settings_ui_warning, warning),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }

                // Row-Level Rejection Reasons
                if (preview.rejectedRows.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = FatRose.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, FatRose.copy(alpha = 0.35f)),
                        modifier = Modifier.testTag("csv_rejected_rows_section")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = contextLabels.getString(R.string.settings_ui_rejected_rows, preview.rejectedRows.size),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = FatRose
                            )
                            preview.rejectedRows.take(6).forEach { rejected ->
                                Text(
                                    text = contextLabels.getString(R.string.settings_ui_row, rejected.rowNumber, rejected.reason),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (preview.rejectedRows.size > 6) {
                                Text(
                                    text = contextLabels.getQuantityString(R.plurals.settings_ui_rejected_more, preview.rejectedRows.size - 6, preview.rejectedRows.size - 6),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Duplicate Handling
                if (preview.duplicateSessionsOrItems > 0) {
                    HorizontalDivider()
                    Text(
                        text = contextLabels.getString(R.string.settings_ui_duplicate_handling),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selectedHandling == CsvDuplicateHandling.SKIP_DUPLICATES,
                                onClick = { selectedHandling = CsvDuplicateHandling.SKIP_DUPLICATES },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 6.dp)
                            .testTag("csv_handling_skip_duplicates")
                    ) {
                        RadioButton(
                            selected = selectedHandling == CsvDuplicateHandling.SKIP_DUPLICATES,
                            onClick = null
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = contextLabels.getString(R.string.settings_ui_skip_confirmed_duplicates_recommended),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = contextLabels.getString(R.string.settings_ui_imports, items(preview.newSessionsOrDays), preview.duplicateSessionsOrItems),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selectedHandling == CsvDuplicateHandling.IMPORT_ALL,
                                onClick = { selectedHandling = CsvDuplicateHandling.IMPORT_ALL },
                                role = Role.RadioButton
                            )
                            .padding(vertical = 6.dp)
                            .testTag("csv_handling_import_all")
                    ) {
                        RadioButton(
                            selected = selectedHandling == CsvDuplicateHandling.IMPORT_ALL,
                            onClick = null
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = contextLabels.getString(R.string.settings_ui_import_all_accepted_rows_including_duplicates),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = contextLabels.getString(R.string.settings_ui_import_all_preview, items(preview.totalCandidateItems)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isImporting && canImportNow,
                onClick = { onConfirmCommit(selectedHandling) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("csv_review_confirm_btn")
            ) {
                Text(if (isImporting) contextLabels.getString(R.string.settings_ui_importing) else contextLabels.getString(R.string.settings_ui_import_accepted_rows))
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isImporting,
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("csv_review_cancel_btn")
            ) {
                Text(contextLabels.getString(R.string.settings_ui_cancel))
            }
        }
    )
}

@Composable
private fun ColumnMappingDropdownRow(
    fieldLabel: String,
    currentHeader: String?,
    availableHeaders: List<String>,
    testTag: String,
    onSelect: (String?) -> Unit
) {
    val contextLabels = androidx.compose.ui.platform.LocalResources.current
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = fieldLabel,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(0.4f)
        )
        Box(modifier = Modifier.weight(0.6f)) {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(testTag),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = currentHeader ?: contextLabels.getString(R.string.settings_ui_unmapped),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (currentHeader == null) FatRose else MaterialTheme.colorScheme.primary
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text(contextLabels.getString(R.string.settings_ui_auto_detect)) },
                    onClick = {
                        expanded = false
                        onSelect(null)
                    }
                )
                availableHeaders.forEach { header ->
                    DropdownMenuItem(
                        text = { Text(header) },
                        onClick = {
                            expanded = false
                            onSelect(header)
                        }
                    )
                }
            }
        }
    }
}

/**
 * Audit 13: Validated backup restore preview dialog showing creation date, schema version,
 * per-section current local vs incoming counts, missing media count, and prominent loss warnings
 * when empty incoming sections would overwrite populated local sections.
 */
@Composable
internal fun BackupRestorePreviewDialog(
    document: String,
    inspection: FullBackupInspection?,
    restoreDiff: BackupRestoreDiff?,
    onConfirmRestore: (allowEmptyBackup: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val contextLabels = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    var checking by remember(document) { mutableStateOf(false) }
    var report by remember(document) { mutableStateOf("") }
    val isEmptyBackup = inspection?.isEmptyValidBackup == true
    val hasDataLossRisk = isEmptyBackup || (restoreDiff?.hasDataLossRisk == true)
    val createdAtText = inspection?.exportedAtEpochMs?.takeIf { it > 0L }?.let { epoch ->
        val date = Date(epoch)
        contextLabels.getString(R.string.settings_ui_created_at,
            android.text.format.DateFormat.getMediumDateFormat(context).format(date),
            android.text.format.DateFormat.getTimeFormat(context).format(date))
    } ?: contextLabels.getString(R.string.settings_ui_not_recorded_in_backup)

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("restore_preview_dialog"),
        title = {
            Text(
                if (isEmptyBackup) contextLabels.getString(R.string.settings_ui_restore_empty_backup) else contextLabels.getString(R.string.settings_ui_review_backup_before_restoring)
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedButton(
                    onClick = {
                        if (!checking) {
                            checking = true
                            report = ""
                            scope.launch {
                                report = try {
                                    val result = BackupRehearsal.verify(context.applicationContext, document)
                                    val heading = contextLabels.getString(if (result.unavailable > 0) R.string.verification_partial else R.string.verification_complete)
                                    val settings = contextLabels.getString(if (result.settings) R.string.verification_settings else R.string.verification_no_settings)
                                    contextLabels.getString(R.string.verification_counts, heading, result.rows, result.photos, result.unavailable, settings)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: RehearsalSpaceError) {
                                    contextLabels.getString(R.string.verification_space)
                                } catch (_: Exception) {
                                    contextLabels.getString(R.string.verification_failed)
                                } finally {
                                    checking = false
                                }
                            }
                        }
                    }, enabled = !checking, modifier = Modifier.testTag("verify_backup")
                ) { Text(contextLabels.getString(if (checking) R.string.verifying_private_copy else R.string.verify_private_copy)) }
                if (report.isNotEmpty()) Text(report, Modifier.testTag("verification_result"))
                // Manifest Header
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = contextLabels.getString(R.string.settings_ui_created, createdAtText),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("restore_preview_created_at")
                        )
                        Text(
                            text = contextLabels.getString(R.string.settings_ui_schema_version_v, inspection?.version ?: 0, inspection?.totalRecords ?: 0),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("restore_preview_schema")
                        )
                        if ((inspection?.missingMediaPhotosCount ?: 0) > 0) {
                            Text(
                                text = contextLabels.getQuantityString(R.plurals.settings_ui_unavailable_photos, inspection?.missingMediaPhotosCount ?: 0, inspection?.missingMediaPhotosCount ?: 0),
                                style = MaterialTheme.typography.bodySmall,
                                color = CarbsAmber,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("restore_preview_missing_media")
                            )
                        }
                    }
                }

                // Prominent Empty-Section / Wipe Warning
                if (hasDataLossRisk) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = FatRose.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, FatRose.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("restore_preview_empty_loss_warning")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (isEmptyBackup) {
                                    contextLabels.getString(R.string.settings_ui_warning_empty_backup_will_erase_all)
                                } else {
                                    contextLabels.getString(R.string.settings_ui_warning_empty_sections_will_erase_existing)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = FatRose
                            )
                            val wipedList = restoreDiff?.sectionRows.orEmpty().filter { it.willErasePopulatedSection }
                                .joinToString(", ") { it.displayLabel(context) }
                            Text(
                                text = if (wipedList.isNotEmpty()) {
                                    contextLabels.getString(R.string.settings_ui_restoring_this_backup_will_clear_populated, wipedList)
                                } else {
                                    contextLabels.getString(R.string.settings_ui_restoring_replaces_all_current_local_workouts)
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                // Per-Section Local vs Incoming Table
                if (restoreDiff != null && restoreDiff.sectionRows.isNotEmpty()) {
                    Text(
                        text = contextLabels.getString(R.string.settings_ui_section_comparison_local_backup),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        restoreDiff.sectionRows.forEach { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("restore_preview_section_${row.key}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = row.displayLabel(context),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (row.willErasePopulatedSection) FontWeight.Bold else FontWeight.Normal,
                                    color = if (row.willErasePopulatedSection) FatRose else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = contextLabels.getString(R.string.settings_ui_section_count_change, row.currentLocalCount, row.incomingBackupCount) +
                                        if (row.willErasePopulatedSection) " " + contextLabels.getString(R.string.settings_ui_will_wipe) else "",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (row.willErasePopulatedSection) FatRose else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else if (inspection != null) {
                    Text(
                        text = contextLabels.getString(R.string.settings_ui_restore_summary, inspection.workoutsCount, inspection.foodLogsCount, inspection.biometricsCount, inspection.habitsCount, inspection.familyGroupsCount),
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Text(
                    text = contextLabels.getString(R.string.settings_ui_previewing_this_backup_makes_no_changes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !checking,
                onClick = { onConfirmRestore(isEmptyBackup) },
                colors = if (hasDataLossRisk) {
                    ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("restore_preview_confirm_btn")
            ) {
                Text(if (isEmptyBackup) contextLabels.getString(R.string.settings_ui_erase_restore_empty) else contextLabels.getString(R.string.settings_ui_restore_backup))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("restore_preview_cancel_btn")
            ) {
                Text(contextLabels.getString(R.string.settings_ui_cancel))
            }
        }
    )
}

private fun app.rynpace.github.data.platform.BackupSectionDiffRow.displayLabel(context: android.content.Context) =
    when (key) {
        "workouts" -> context.getString(R.string.settings_ui_section_workouts)
        "foodLogs" -> context.getString(R.string.settings_ui_section_foodlogs)
        "biometrics" -> context.getString(R.string.settings_ui_section_biometrics)
        "habits" -> context.getString(R.string.settings_ui_section_habits)
        "cardio" -> context.getString(R.string.settings_ui_section_cardio)
        "routines" -> context.getString(R.string.settings_ui_section_routines)
        "familyGroups" -> context.getString(R.string.settings_ui_section_familygroups)
        "progressPhotos" -> context.getString(R.string.settings_ui_section_progressphotos)
        "wellness" -> context.getString(R.string.settings_ui_section_wellness)
        else -> label
    }
