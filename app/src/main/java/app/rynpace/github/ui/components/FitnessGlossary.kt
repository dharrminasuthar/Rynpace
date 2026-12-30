package app.rynpace.github.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.R

/**
 * Shared plain-language fitness terminology glossary (CoreMetric Audit 19).
 * Uses localized string resources with real examples and units across Train, Stats, Today, and Settings.
 */
enum class FitnessTerm(
    val abbreviation: String,
    val tagKey: String,
    @StringRes val fullNameRes: Int,
    @StringRes val summaryRes: Int,
    @StringRes val exampleRes: Int,
    @StringRes val unitHintRes: Int
) {
    RPE(
        abbreviation = "RPE",
        tagKey = "rpe",
        fullNameRes = R.string.glossary_rpe_full,
        summaryRes = R.string.glossary_rpe_summary,
        exampleRes = R.string.glossary_rpe_example,
        unitHintRes = R.string.glossary_rpe_unit
    ),
    ONE_RM(
        abbreviation = "1RM",
        tagKey = "1rm",
        fullNameRes = R.string.glossary_1rm_full,
        summaryRes = R.string.glossary_1rm_summary,
        exampleRes = R.string.glossary_1rm_example,
        unitHintRes = R.string.glossary_1rm_unit
    ),
    ROM(
        abbreviation = "ROM",
        tagKey = "rom",
        fullNameRes = R.string.glossary_rom_full,
        summaryRes = R.string.glossary_rom_summary,
        exampleRes = R.string.glossary_rom_example,
        unitHintRes = R.string.glossary_rom_unit
    ),
    TDEE(
        abbreviation = "TDEE",
        tagKey = "tdee",
        fullNameRes = R.string.glossary_tdee_full,
        summaryRes = R.string.glossary_tdee_summary,
        exampleRes = R.string.glossary_tdee_example,
        unitHintRes = R.string.glossary_tdee_unit
    ),
    BMR(
        abbreviation = "BMR",
        tagKey = "bmr",
        fullNameRes = R.string.glossary_bmr_full,
        summaryRes = R.string.glossary_bmr_summary,
        exampleRes = R.string.glossary_bmr_example,
        unitHintRes = R.string.glossary_bmr_unit
    ),
    ACWR(
        abbreviation = "ACWR",
        tagKey = "acwr",
        fullNameRes = R.string.glossary_acwr_full,
        summaryRes = R.string.glossary_acwr_summary,
        exampleRes = R.string.glossary_acwr_example,
        unitHintRes = R.string.glossary_acwr_unit
    ),
    PR(
        abbreviation = "PR",
        tagKey = "pr",
        fullNameRes = R.string.glossary_pr_full,
        summaryRes = R.string.glossary_pr_summary,
        exampleRes = R.string.glossary_pr_example,
        unitHintRes = R.string.glossary_pr_unit
    ),
    RHR(
        abbreviation = "RHR",
        tagKey = "rhr",
        fullNameRes = R.string.glossary_rhr_full,
        summaryRes = R.string.glossary_rhr_summary,
        exampleRes = R.string.glossary_rhr_example,
        unitHintRes = R.string.glossary_rhr_unit
    )
}

data class ResolvedGlossaryTerm(
    val abbreviation: String,
    val fullName: String,
    val plainSummary: String,
    val example: String,
    val unitHint: String
)

object FitnessGlossary {
    val allTerms: List<FitnessTerm> = FitnessTerm.entries

    fun findByAbbreviation(raw: String): FitnessTerm? {
        val normalized = raw.trim().uppercase()
        return FitnessTerm.entries.firstOrNull {
            it.abbreviation.equals(normalized, ignoreCase = true) ||
                it.tagKey.equals(normalized, ignoreCase = true)
        }
    }

    fun resolve(context: android.content.Context, term: FitnessTerm): ResolvedGlossaryTerm =
        ResolvedGlossaryTerm(
            abbreviation = term.abbreviation,
            fullName = context.getString(term.fullNameRes),
            plainSummary = context.getString(term.summaryRes),
            example = context.getString(term.exampleRes),
            unitHint = context.getString(term.unitHintRes)
        )
}

/**
 * Accessible 48dp help button that opens the shared plain-language glossary dialog
 * without mutating any parent screen draft or form state.
 */
@Composable
fun GlossaryTermHelpButton(
    term: FitnessTerm,
    modifier: Modifier = Modifier,
    testTagOverride: String? = null
) {
    var showDialog by remember { mutableStateOf(false) }

    IconButton(
        onClick = { showDialog = true },
        modifier = modifier.testTag(testTagOverride ?: "glossary_help_${term.tagKey}")
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.HelpOutline,
            contentDescription = "Explain ${term.abbreviation}",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
    }

    if (showDialog) {
        FitnessGlossaryDialog(
            initialTerm = term,
            onDismiss = { showDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FitnessGlossaryDialog(
    initialTerm: FitnessTerm = FitnessTerm.RPE,
    onDismiss: () -> Unit
) {
    var selectedTerm by remember(initialTerm) { mutableStateOf(initialTerm) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("fitness_glossary_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.glossary_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = "${selectedTerm.abbreviation} — ${stringResource(selectedTerm.fullNameRes)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("glossary_selected_term_title")
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(selectedTerm.summaryRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("glossary_selected_term_summary")
                        )
                        Text(
                            text = stringResource(selectedTerm.exampleRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(selectedTerm.unitHintRes),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Browse other terms",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FitnessGlossary.allTerms.forEach { term ->
                        FilterChip(
                            selected = term == selectedTerm,
                            onClick = { selectedTerm = term },
                            label = { Text(term.abbreviation) },
                            modifier = Modifier.testTag("glossary_chip_${term.tagKey}")
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("glossary_dismiss_button")
            ) {
                Text(stringResource(R.string.glossary_close))
            }
        }
    )
}
