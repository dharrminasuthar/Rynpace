package app.rynpace.github.ui.wellness

import app.rynpace.github.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.rynpace.github.data.CoreMetricDomain
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.ProteinEmerald

internal fun WeeklyReviewSummary.period(resources: android.content.res.Resources): String =
    resources.getString(R.string.rp_period, CoreMetricDomain.shiftDateKey(endDate, -6), endDate)

@Composable
internal fun WeeklyReviewCard(
    current: Boolean,
    resetWeek: () -> Unit,
    review: WeeklyReviewSummary,
    prefs: UserPreferences,
    aiWeeklyReviewText: String?,
    isAnalyzingWeeklyAi: Boolean,
    aiWeeklyError: String?,
    onRunWeeklyAiReview: () -> Unit,
    onShareWeeklyCard: () -> Unit
) {
    val resources = androidx.compose.ui.platform.LocalResources.current
    val scoreColor = when {
        review.consistencyScore >= 75 -> ProteinEmerald
        review.consistencyScore >= 45 -> CarbsAmber
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = scoreColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, scoreColor.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "${review.consistencyScore}",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = scoreColor
                            )
                            Text(
                                text = stringResource(R.string.feature_maximum_score),
                                style = MaterialTheme.typography.labelSmall,
                                color = scoreColor
                            )
                        }
                    }
                    Column {
                        Text(stringResource(R.string.ui_7_day_weekly_review), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        Text(
                            text = stringResource(R.string.ui_nutrition_training_weight_consistency),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onShareWeeklyCard,
                    modifier = Modifier.testTag("share_weekly_review_card_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = stringResource(R.string.a11y_share_weekly_review_card),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text(review.period(resources), style = MaterialTheme.typography.bodyMedium)
            if (!current) {
                TextButton(resetWeek, Modifier.testTag("recap_current_week")) {
                    Text(stringResource(R.string.rp_current_week))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WeeklyStatChip(
                    label = stringResource(R.string.weekly_stat_workouts),
                    value = "${review.workoutsThisWeek}",
                    modifier = Modifier.weight(1f)
                )
                WeeklyStatChip(
                    label = stringResource(R.string.weekly_stat_volume),
                    value = UnitFormatters.formatVolume(review.totalVolumeWeekKg, prefs.weightUnit),
                    modifier = Modifier.weight(1f)
                )
                WeeklyStatChip(
                    label = stringResource(R.string.weekly_stat_calories),
                    value = if (review.calorieDays > 0) "${review.avgCalories7d}" else "—",
                    modifier = Modifier.weight(1f)
                )
                val deltaLabel = review.weightDeltaKg?.let { d ->
                    val sign = if (d >= 0) "+" else ""
                    "$sign${UnitFormatters.formatWeight(d, prefs.weightUnit)}"
                } ?: "—"
                WeeklyStatChip(
                    label = stringResource(R.string.weekly_stat_weight),
                    value = deltaLabel,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(stringResource(R.string.rp_week_summary, review.activeDays,
                review.workoutsThisWeek, review.cardioCount))
            Text(if (review.stepDays == 0) stringResource(R.string.rp_step_days, 0)
                else stringResource(R.string.rp_week_steps, review.totalSteps, review.stepDays))
            Text(stringResource(R.string.rp_week_food, review.calorieDays))

            if (prefs.coachingPromptsEnabled && review.coachingInsights.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text(
                                text = stringResource(R.string.ui_weekly_coaching_insights),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        review.coachingInsights.take(3).forEach { insight ->
                            Text(
                                text = stringResource(R.string.feature_bullet, insight.resolve(resources)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // The on-demand coach reads the current week only. Never mix it into an older report.
            if (!current) return@Column
            FilledTonalButton(
                onClick = onRunWeeklyAiReview,
                enabled = !isAnalyzingWeeklyAi,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("weekly_ai_deep_review_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (isAnalyzingWeeklyAi) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.ui_generating_ai_weekly_analysis))
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (aiWeeklyReviewText == null) stringResource(R.string.feature_choice_ai_deep_weekly_analysis) else stringResource(R.string.feature_choice_refresh_ai_analysis))
                }
            }

            aiWeeklyError?.let { err ->
                Text(text = err, style = MaterialTheme.typography.labelSmall, color = FatRose)
            }

            if (!aiWeeklyReviewText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Text(
                        text = aiWeeklyReviewText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WeeklyStatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
