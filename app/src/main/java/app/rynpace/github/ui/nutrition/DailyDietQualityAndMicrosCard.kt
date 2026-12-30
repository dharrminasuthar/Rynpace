package app.rynpace.github.ui.nutrition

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
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.nutrition.FoodQualityAndMicrosEngine
import app.rynpace.github.ui.components.tabularNums

/**
 * Yuka-style 0-100 Daily Diet Quality Score + Cronometer-style Key Micronutrients & Electrolyte Balances
 * surfaced directly on Fuel -> Diary so users never have to hunt on hidden sub-tabs.
 */
@Composable
fun DailyDietQualityAndMicrosCard(
    todayLogs: List<FoodLogEntity>,
    modifier: Modifier = Modifier
) {
    val report = remember(todayLogs) { FoodQualityAndMicrosEngine.analyzeDailyDietQuality(todayLogs) }
    var expandedAll by rememberSaveable { mutableStateOf(false) }

    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    val scoreColor: Color = when {
        report.score == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        report.score >= 75 -> inks.proteinInk
        report.score >= 55 -> inks.carbsInk
        else -> inks.fatInk
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("fuel_diet_quality_micros_card"),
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Eco, null, tint = scoreColor, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Diet Quality & Micros",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = scoreColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = if (report.score > 0) "${report.score}/100 · ${report.ratingLabel}" else report.ratingLabel,
                        style = MaterialTheme.typography.labelSmall.tabularNums().copy(fontWeight = FontWeight.Bold),
                        color = scoreColor,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = report.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val visibleBars = if (expandedAll) report.allMicroBars else report.topGlanceBars
            val barRows = visibleBars.chunked(2)
            barRows.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { bar ->
                        val barColor = when {
                            bar.isUpperLimit && bar.percent > 100 -> inks.fatInk
                            bar.isUpperLimit && bar.percent > 80 -> inks.carbsInk
                            !bar.isUpperLimit && bar.percent >= 80 -> inks.proteinInk
                            !bar.isUpperLimit && bar.percent >= 40 -> inks.hydrationInk
                            else -> inks.carbsInk
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = bar.name,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${bar.percent}%",
                                    style = MaterialTheme.typography.labelSmall.tabularNums(),
                                    color = barColor
                                )
                            }
                            LinearProgressIndicator(
                                progress = { bar.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = barColor,
                                trackColor = barColor.copy(alpha = 0.14f)
                            )
                            Text(
                                text = "${bar.consumed} / ${bar.target.toInt()} ${bar.unit}",
                                style = MaterialTheme.typography.labelSmall.tabularNums(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    if (pair.size == 1) {
                        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    }
                }
            }

            if (report.ratios.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                report.ratios.forEach { ratio ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${ratio.label} (${ratio.ratioText})",
                            style = MaterialTheme.typography.labelSmall.tabularNums().copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = ratio.status,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ratio.isBalanced) inks.proteinInk else inks.carbsInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            TextButton(
                onClick = { expandedAll = !expandedAll },
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag("fuel_micros_expand_toggle")
            ) {
                Text(if (expandedAll) "Show compact view" else "Show all 11 nutrients")
                Icon(
                    imageVector = if (expandedAll) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
