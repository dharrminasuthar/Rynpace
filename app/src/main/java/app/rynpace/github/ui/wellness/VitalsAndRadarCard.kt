package app.rynpace.github.ui.wellness

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.ReadinessLogEntity
import app.rynpace.github.data.wellness.VitalTrendTone
import app.rynpace.github.data.wellness.VitalsAndHealthInsightsEngine
import app.rynpace.github.ui.components.tabularNums

/**
 * WHOOP / Oura / Samsung Health-inspired Vitals & Symptom Radar card for Today:
 * Displays Daily Strain (0-21), Sleep + 7d Debt, Resting HR vs personal baseline,
 * Body Feel, and multi-signal Symptom/Overtraining Radar in one clean 20dp card.
 */
@Composable
fun OvernightVitalsAndRadarCard(
    biometrics: List<BiometricLogEntity>,
    readinessLogs: List<ReadinessLogEntity>,
    todaySteps: Int,
    workoutsTodayCount: Int,
    todaySleepHoursOverride: Double? = null,
    todayRhrOverride: Int? = null,
    onOpenCheckIn: () -> Unit,
    onOpenRecovery: () -> Unit,
    modifier: Modifier = Modifier
) {
    val summary = remember(biometrics, readinessLogs, todaySteps, workoutsTodayCount, todaySleepHoursOverride, todayRhrOverride) {
        VitalsAndHealthInsightsEngine.computeVitalsSummary(
            biometrics = biometrics,
            readinessLogs = readinessLogs,
            todaySteps = todaySteps,
            workoutsTodayCount = workoutsTodayCount,
            todaySleepHoursOverride = todaySleepHoursOverride,
            todayRhrOverride = todayRhrOverride
        )
    }

    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    fun toneColor(tone: VitalTrendTone): Color = when (tone) {
        VitalTrendTone.OPTIMAL -> inks.proteinInk
        VitalTrendTone.WATCH -> inks.carbsInk
        VitalTrendTone.STRAIN -> inks.fatInk
    }

    val radarColor = toneColor(summary.symptomRadar.tone)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("today_vitals_radar_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.HealthAndSafety,
                        contentDescription = null,
                        tint = radarColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Vitals & Symptom Radar",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = radarColor.copy(alpha = 0.15f)
                ) {
                    Text(
                        text = summary.symptomRadar.level,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = radarColor,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            // 2x2 Baseline Vitals Grid
            val rows = summary.signals.chunked(2)
            rows.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { tile ->
                        val dotColor = toneColor(tile.tone)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    if (tile.title == "Body Feel" || tile.title == "Sleep" || tile.title == "Resting HR") onOpenCheckIn()
                                    else onOpenRecovery()
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Text(
                                        text = tile.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = tile.valueText,
                                    style = MaterialTheme.typography.titleSmall.tabularNums().copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tile.baselineText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = radarColor.copy(alpha = 0.09f),
                border = BorderStroke(1.dp, radarColor.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = summary.symptomRadar.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}
