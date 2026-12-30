package app.rynpace.github.ui.workout

import androidx.compose.ui.res.pluralStringResource
import app.rynpace.github.R
import androidx.compose.ui.res.stringResource
import app.rynpace.github.data.local.durationSourceLabel
import androidx.compose.ui.semantics.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.local.CardioSessionEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.ProteinEmerald

@Composable
internal fun CardioHistoryCard(
    item: CardioSessionEntity,
    prefs: UserPreferences,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(HydrationSky.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.DirectionsRun,
                    contentDescription = null,
                    tint = HydrationSky,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.activityType,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                val distPart = if (item.distanceKm > 0.0) {
                    " • ${UnitFormatters.formatDistance(item.distanceKm, prefs.distanceUnit)}"
                } else ""
                val hrPart = item.avgHeartRateBpm?.let { stringResource(R.string.tracking_heart_rate, it) }.orEmpty()
                Text(
                    text = stringResource(R.string.feature_cardio_summary, CoreMetricDomain.formatDisplayDate(item.dateKey), item.durationMinutes, distPart, hrPart),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ProteinEmerald.copy(alpha = 0.14f)
            ) {
                Text(
                    text = stringResource(R.string.feature_energy, item.caloriesBurned),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = ProteinEmerald,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = stringResource(R.string.a11y_delete_cardio_session),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun WorkoutHistoryCard(
    item: WorkoutSessionWithSets,
    prefs: UserPreferences,
    onCloneClick: () -> Unit,
    onEditClick: () -> Unit,
    onShareClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onInspectExercise: (String, String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val grouped = remember(item.sets) { item.sets.groupBy { it.exerciseName } }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .testTag("workout_history_card_${item.session.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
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
                            text = item.session.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.session.prCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = CarbsAmber.copy(alpha = 0.16f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.EmojiEvents,
                                        contentDescription = stringResource(R.string.a11y_personal_record),
                                        tint = CarbsAmber,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.feature_record_count, item.session.prCount),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = CarbsAmber
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.tr_session_id, item.session.id.toString(),
                            java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(item.session.startedAtEpochMs))),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val burnSuffix = if (item.session.estimatedCaloriesBurned > 0) stringResource(R.string.tracking_estimated_burn, stringResource(R.string.tracking_whole_number, item.session.estimatedCaloriesBurned)) else ""
                    Text(
                        text = pluralStringResource(R.plurals.feature_workout_summary, item.sets.size, CoreMetricDomain.formatDisplayDate(item.session.dateKey), item.session.durationMinutes, item.sets.size, burnSuffix, item.session.durationSourceLabel()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = UnitFormatters.formatVolume(item.session.totalVolumeKg, prefs.weightUnit),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onCloneClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("clone_workout_${item.session.id}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.ui_repeat), style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onEditClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("edit_workout_${item.session.id}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.ui_edit), style = MaterialTheme.typography.labelMedium)
                }
                IconButton(
                    onClick = onShareClick,
                    modifier = Modifier.testTag("share_workout_card_${item.session.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = stringResource(R.string.a11y_share_workout_summary_card),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onDeleteClick) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = stringResource(R.string.a11y_delete_workout),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(grouped.keys.toList()) { exerciseName ->
                    val count = grouped[exerciseName]?.size ?: 0
                    val group = grouped[exerciseName]?.firstOrNull()?.muscleGroup ?: "Full Body"
                    Surface(
                        modifier = Modifier.clickable { onInspectExercise(exerciseName, group) },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = stringResource(R.string.feature_history_count, exerciseName, count),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    grouped.forEach { (exerciseName, exerciseSets) ->
                        val group = exerciseSets.firstOrNull()?.muscleGroup ?: "Full Body"
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = exerciseName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                TextButton(onClick = { onInspectExercise(exerciseName, group) }) {
                                    Text(stringResource(R.string.ui_form_guide), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            exerciseSets.sortedBy { it.setOrder }.forEachIndexed { idx, set ->
                                val est1Rm = CoreMetricDomain.estimateOneRepMaxKg(set.weightKg, set.reps)
                                val typeTag = when (set.setType) {
                                    "WARMUP" -> "[W] "
                                    "DROP" -> "[D] "
                                    "FAILURE" -> "[F] "
                                    else -> ""
                                }
                                val rpeTag = set.rpe?.let { " • @${if (it % 1.0 == 0.0) it.toInt() else it}" }.orEmpty()
                                val ssTag = set.supersetGroup?.let { " [SS $it]" }.orEmpty()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.feature_history_set, typeTag, idx + 1, UnitFormatters.formatWeight(set.weightKg, prefs.weightUnit), set.reps, rpeTag, ssTag),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (set.setType == "WARMUP") stringResource(R.string.tracking_warmup) else stringResource(R.string.tracking_estimated_max, UnitFormatters.formatWeight(est1Rm, prefs.weightUnit)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    if (item.session.notes.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.feature_notes, item.session.notes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
