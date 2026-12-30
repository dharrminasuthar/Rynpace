package app.rynpace.github.ui.progress

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily

/**
 * Weekly Sets-Per-Muscle Hypertrophy Volume Landmark Tracker (MEV / Optimal Growth / MRV).
 */
@Composable
fun WeeklyMuscleVolumeCard(
    volumes: List<MuscleWeeklyVolume>,
    modifier: Modifier = Modifier
) {
    val totalWorkingSets = volumes.sumOf { it.workingSets7d }
    val inOptimalCount = volumes.count { it.workingSets7d in it.mevTarget..it.optimalMax }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("weekly_muscle_volume_card"),
        shape = RoundedCornerShape(20.dp),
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.FitnessCenter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Weekly Muscle Volume (7d)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Working sets vs hypertrophy MEV–Optimal landmarks",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = ProteinEmerald.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "$totalWorkingSets sets",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = TelemetryMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ProteinEmerald,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                volumes.forEach { item ->
                    val (zoneLabel, zoneColor) = when {
                        item.workingSets7d == 0 -> "Not Hit" to MaterialTheme.colorScheme.onSurfaceVariant
                        item.workingSets7d < item.mevTarget -> "Below MEV" to CarbsAmber
                        item.workingSets7d <= item.optimalMax -> "Optimal" to ProteinEmerald
                        item.workingSets7d <= item.mrvCap -> "High Load" to CarbsAmber
                        else -> "Over MRV" to FatRose
                    }
                    val progress = (item.workingSets7d.toFloat() / item.optimalMax.toFloat()).coerceIn(0f, 1f)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.muscleGroup,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${item.workingSets7d} / ${item.mevTarget}–${item.optimalMax} sets",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = zoneColor.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = zoneLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = zoneColor,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = zoneColor,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            }

            Text(
                text = if (inOptimalCount > 0) {
                    "$inOptimalCount of ${volumes.size} muscle groups are in the optimal weekly hypertrophy zone (warm-up sets excluded)."
                } else {
                    "Aim for MEV–Optimal working sets per muscle group each week for steady hypertrophy."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
