package app.rynpace.github.ui.progress

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.nutrition.AdaptiveExpenditureEngine
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.components.tabularNums
import kotlin.math.abs

/**
 * MacroFactor / Happy Scale-inspired Scale vs. EWMA Trend Weight summary card.
 * Smooths out daily water-weight fluctuations so users see their true trajectory.
 */
@Composable
fun ScaleVsTrendWeightCard(
    biometrics: List<BiometricLogEntity>,
    weightUnit: WeightUnit,
    modifier: Modifier = Modifier
) {
    val series = remember(biometrics) {
        val asc = biometrics
            .filter { it.weightKg != null && it.weightKg > 0.0 }
            .groupBy { it.dateKey }
            .mapValues { (_, rows) -> rows.maxByOrNull { it.recordedAtEpochMs }?.weightKg ?: 0.0 }
            .entries
            .sortedBy { it.key }
            .map { it.key to it.value }
        AdaptiveExpenditureEngine.computeTrendWeightSeries(asc)
    }

    if (series.size < 2) return

    val latest = series.last()
    val weekAgo = series.getOrNull((series.size - 8).coerceAtLeast(0)) ?: series.first()
    val trendDelta7dKg = latest.trendKg - weekAgo.trendKg
    val scaleVsTrendKg = latest.scaleKg - latest.trendKg
    val unitSuffix = if (weightUnit == WeightUnit.LB) "lb" else "kg"
    val factor = if (weightUnit == WeightUnit.LB) 2.20462 else 1.0

    fun fmtSigned(deltaKg: Double): String {
        val v = deltaKg * factor
        val sign = if (v > 0.05) "+" else if (v < -0.05) "-" else ""
        return String.format(java.util.Locale.US, "%s%.1f %s", sign, abs(v), unitSuffix)
    }

    val fluctuationNote = when {
        abs(scaleVsTrendKg) < 0.25 -> "Scale matches your true trend — very steady hydration."
        scaleVsTrendKg > 0 -> "Scale is ${fmtSigned(scaleVsTrendKg)} above trend (normal water/sodium shift)."
        else -> "Scale is ${fmtSigned(scaleVsTrendKg)} below trend (lighter hydration today)."
    }

    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stats_scale_vs_trend_weight_card"),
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
                Text(
                    text = "Scale vs. Trend Weight",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = inks.hydrationInk.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "7d trend ${fmtSigned(trendDelta7dKg)}",
                        style = MaterialTheme.typography.labelSmall.tabularNums().copy(fontWeight = FontWeight.Bold),
                        color = inks.hydrationInk,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Latest Scale",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = UnitFormatters.formatWeight(latest.scaleKg, weightUnit),
                            style = MaterialTheme.typography.titleMedium.tabularNums().copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = inks.proteinInk.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, inks.proteinInk.copy(alpha = 0.30f))
                ) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "True Trend (EWMA)",
                            style = MaterialTheme.typography.labelSmall,
                            color = inks.proteinInk
                        )
                        Text(
                            text = UnitFormatters.formatWeight(latest.trendKg, weightUnit),
                            style = MaterialTheme.typography.titleMedium.tabularNums().copy(fontWeight = FontWeight.Bold),
                            color = inks.proteinInk
                        )
                    }
                }
            }

            Text(
                text = fluctuationNote,
                style = MaterialTheme.typography.bodySmall,
                color = if (abs(scaleVsTrendKg) >= 0.8) inks.carbsInk else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
