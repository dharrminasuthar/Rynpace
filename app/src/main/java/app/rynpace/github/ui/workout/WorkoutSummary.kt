package app.rynpace.github.ui.workout

import androidx.compose.ui.res.pluralStringResource
import app.rynpace.github.R
import androidx.compose.ui.res.stringResource
import app.rynpace.github.ui.ScrollableFormDialog
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Share
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroObsidianStart
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PostWorkoutSummaryDialog(
    summary: CompletedWorkoutSummary,
    prefs: UserPreferences,
    onShareCard: () -> Unit,
    onDismiss: () -> Unit
) {
    val reviewShare = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (reviewShare.value) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { reviewShare.value = false },
            title = { Text(stringResource(R.string.ux_review_share)) },
            text = { Text(stringResource(R.string.ux_share_details)) },
            confirmButton = {
                TextButton({ reviewShare.value = false; onShareCard() }, Modifier.testTag("confirm_share_workout")) {
                    Text(stringResource(R.string.ui_share_card))
                }
            },
            dismissButton = { TextButton({ reviewShare.value = false }) { Text(stringResource(R.string.ui_cancel)) } }
        )
        return
    }
    val session = summary.sessionWithSets.session
    val workingSets = summary.sessionWithSets.sets.filter(app.rynpace.github.data.UnifiedFitnessIntelligence::isCompletedWorkingSet)
    val topLifts = remember(summary.sessionWithSets.sets) {
        workingSets
            .groupBy { it.exerciseName }
            .mapNotNull { (exName, exSets) ->
                val best = exSets.maxByOrNull { CoreMetricDomain.estimateOneRepMaxKg(it.weightKg, it.reps) }
                    ?: return@mapNotNull null
                exName to best
            }
            .take(4)
    }

    ScrollableFormDialog(
        onDismissRequest = onDismiss,
        containerColor = HeroObsidianStart,
        contentColor = HeroTextPrimary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (summary.isEdited) stringResource(R.string.feature_choice_workout_updated) else stringResource(R.string.feature_choice_workout_complete),
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ProteinEmerald
                )
                Text(
                    text = session.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = HeroTextPrimary
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (summary.newPrExercises.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CarbsAmber.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, CarbsAmber.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.EmojiEvents,
                                contentDescription = stringResource(R.string.a11y_new_pr_trophy),
                                tint = CarbsAmber,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = pluralStringResource(R.plurals.feature_personal_records, summary.newPrExercises.size, summary.newPrExercises.size),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = CarbsAmber
                                )
                                Text(
                                    text = summary.newPrExercises.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HeroTextPrimary
                                )
                            }
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryStatPill(
                        label = stringResource(R.string.tracking_total_volume),
                        value = UnitFormatters.formatVolume(session.totalVolumeKg, prefs.weightUnit),
                        accent = PlasmaMagenta,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SummaryStatPill(
                        label = stringResource(R.string.tracking_duration),
                        value = stringResource(R.string.tracking_duration_minutes, session.durationMinutes),
                        accent = HydrationSky,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryStatPill(
                        label = stringResource(R.string.tracking_total_sets),
                        value = "${summary.sessionWithSets.sets.size}",
                        accent = ProteinEmerald,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SummaryStatPill(
                        label = stringResource(R.string.tracking_estimate),
                        value = stringResource(R.string.tracking_estimated_calories, stringResource(R.string.tracking_whole_number, summary.estimatedCaloriesBurned)),
                        accent = CarbsAmber,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (topLifts.isNotEmpty()) {
                    HorizontalDivider(color = HeroBorderRim)
                    Text(
                        text = stringResource(R.string.ui_top_lifts_caps),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                        color = HeroTextSecondary
                    )
                    topLifts.forEach { (name, best) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodySmall,
                                color = HeroTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.feature_best_set, UnitFormatters.formatWeight(best.weightKg, prefs.weightUnit), best.reps),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = TelemetryMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = ProteinEmerald
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)
                .testTag("post_workout_done_button")) { Text(stringResource(R.string.ui_done)) }
        },
        dismissButton = {
                TextButton(onClick = { reviewShare.value = true }, modifier = Modifier.heightIn(min = 48.dp)
                .testTag("post_workout_share_card_button")) {
                Icon(Icons.Default.Share, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.ui_share_card))
            }
        }
    )
}

@Composable
private fun SummaryStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, HeroBorderRim)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
                color = HeroTextSecondary
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = TelemetryMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = accent
            )
        }
    }
}
