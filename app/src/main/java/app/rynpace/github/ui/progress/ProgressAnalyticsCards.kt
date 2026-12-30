package app.rynpace.github.ui.progress

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.ProteinEmerald
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
fun ActivityConsistencyHeatmapCard(
    days: List<ActivityHeatmapDay>,
    modifier: Modifier = Modifier
) {
    if (days.isEmpty()) return

    val activeDaysCount = remember(days) { days.count { it.intensity > 0 } }
    val weeks = remember(days) { days.chunked(7) }
    var selectedDay by remember(days) { mutableStateOf(days.lastOrNull()) }
    val scrollState = rememberScrollState()

    LaunchedEffect(weeks.size) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    val emptyColor = MaterialTheme.colorScheme.surfaceVariant
    val levelColors = listOf(
        emptyColor,
        ProteinEmerald.copy(alpha = 0.28f),
        ProteinEmerald.copy(alpha = 0.52f),
        ProteinEmerald.copy(alpha = 0.78f),
        ProteinEmerald
    )

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("activity_heatmap_card"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = ProteinEmerald,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Daily activity · ${days.first().dateKey} – ${days.last().dateKey}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$activeDaysCount / ${days.size} active days · strength, cardio, food or step goal",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                weeks.forEach { week ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        week.forEach { day ->
                            val isSelected = selectedDay?.dateKey == day.dateKey
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .semantics { contentDescription = "${day.dateKey} · ${day.summary}" }
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(levelColors[day.intensity.coerceIn(0, 4)])
                                    .then(
                                        if (isSelected) Modifier.border(
                                            1.5.dp,
                                            MaterialTheme.colorScheme.onSurface,
                                            RoundedCornerShape(4.dp)
                                        ) else Modifier
                                    )
                                    .clickable { selectedDay = day },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(day.stepMark, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }

            Text("Steps · no data   0 measured zero   – below goal   ✓ met   ? no goal. Older entries without a saved goal use the current goal.",
                style = MaterialTheme.typography.bodySmall)
            selectedDay?.let { day ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = CoreMetricDomain.formatDisplayDate(day.dateKey),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = day.summary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = levelColors[day.intensity.coerceIn(0, 4)]
                        ) {
                            Text(
                                text = "Lvl ${day.intensity}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (day.intensity >= 3) Color.White else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Less",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                levelColors.forEach { col ->
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(col)
                    )
                    Spacer(Modifier.width(3.dp))
                }
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "More",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun GoalWeightEtaCard(
    latestWeightKg: Double?,
    goalWeightKg: Double?,
    weightWeeklyRateKg: Double?,
    weightUnit: WeightUnit,
    onSetGoalWeightKg: (Double?) -> Unit,
    modifier: Modifier = Modifier
) {
    var showEditGoalDialog by remember { mutableStateOf(false) }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("goal_weight_eta_card"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Flag,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Goal Weight ETA Forecast",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Projected from your recent weigh-in trend",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FilledTonalButton(
                    onClick = { showEditGoalDialog = true },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("edit_goal_weight_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (goalWeightKg == null) "Set Goal" else "Edit")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ForecastPill(
                    label = "Current",
                    value = latestWeightKg?.let { UnitFormatters.formatWeight(it, weightUnit) } ?: "—",
                    accent = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                ForecastPill(
                    label = "Goal",
                    value = goalWeightKg?.let { UnitFormatters.formatWeight(it, weightUnit) } ?: "Not set",
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                val rateLabel = weightWeeklyRateKg?.let { rateKg ->
                    val rateDisp = UnitFormatters.kgToDisplay(rateKg, weightUnit)
                    val sign = if (rateDisp > 0.0) "+" else ""
                    String.format(Locale.US, "%s%.2f %s/wk", sign, rateDisp, weightUnit.label)
                } ?: "Need 2+ logs"
                ForecastPill(
                    label = "Trend",
                    value = rateLabel,
                    accent = ProteinEmerald,
                    modifier = Modifier.weight(1f)
                )
            }

            val forecastMessage: Pair<String, Color> = when {
                goalWeightKg == null ->
                    "Set a target weight above to calculate your estimated arrival date." to MaterialTheme.colorScheme.onSurfaceVariant
                latestWeightKg == null ->
                    "Log at least two weigh-ins in Body & Photos to project your ETA." to MaterialTheme.colorScheme.onSurfaceVariant
                abs(goalWeightKg - latestWeightKg) <= 0.35 ->
                    "You have reached your goal weight (${UnitFormatters.formatWeight(goalWeightKg, weightUnit)})!" to ProteinEmerald
                weightWeeklyRateKg == null ->
                    "An estimate needs at least three weigh-in days over a week and a recent reading." to MaterialTheme.colorScheme.onSurfaceVariant
                else -> {
                    val deltaKg = goalWeightKg - latestWeightKg // negative if cutting, positive if bulking
                    val movingTowardGoal = (deltaKg < 0 && weightWeeklyRateKg < -0.04) ||
                        (deltaKg > 0 && weightWeeklyRateKg > 0.04)
                    if (!movingTowardGoal || deltaKg / weightWeeklyRateKg > 104) {
                        val remainingDisp = UnitFormatters.formatWeight(abs(deltaKg), weightUnit)
                        "Remaining: $remainingDisp. The trend does not support a reliable arrival date." to CarbsAmber
                    } else {
                        val weeksRemaining = (deltaKg / weightWeeklyRateKg).coerceIn(0.1, 200.0)
                        val daysRemaining = ceil(weeksRemaining * 7.0).toInt().coerceAtLeast(1)
                        val etaDateKey = CoreMetricDomain.shiftDateKey(CoreMetricDomain.todayDateKey(), daysRemaining)
                        val weeksRounded = (weeksRemaining * 10.0).roundToInt() / 10.0
                        "Rough estimate if this trend holds · ${CoreMetricDomain.formatDisplayDate(etaDateKey)} (~$weeksRounded weeks at current pace)" to ProteinEmerald
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = forecastMessage.second.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = forecastMessage.first,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = forecastMessage.second,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }

    if (showEditGoalDialog) {
        var goalInput by remember(goalWeightKg, weightUnit) {
            mutableStateOf(
                goalWeightKg?.let {
                    String.format(Locale.US, "%.1f", UnitFormatters.kgToDisplay(it, weightUnit))
                } ?: ""
            )
        }
        AlertDialog(
            onDismissRequest = { showEditGoalDialog = false },
            title = { Text("Set Goal Weight") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your target body weight in ${weightUnit.label}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = goalInput,
                        onValueChange = { goalInput = it },
                        label = { Text("Goal Weight (${weightUnit.label})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("goal_weight_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = goalInput.replace(",", ".").toDoubleOrNull()
                        val kg = parsed?.takeIf { it > 0.0 }?.let { UnitFormatters.displayToKg(it, weightUnit) }
                        onSetGoalWeightKg(kg)
                        showEditGoalDialog = false
                    },
                    modifier = Modifier.testTag("save_goal_weight_button")
                ) {
                    Text("Save Goal")
                }
            },
            dismissButton = {
                Row {
                    if (goalWeightKg != null) {
                        TextButton(
                            onClick = {
                                onSetGoalWeightKg(null)
                                showEditGoalDialog = false
                            }
                        ) { Text("Clear") }
                    }
                    TextButton(onClick = { showEditGoalDialog = false }) { Text("Cancel") }
                }
            }
        )
    }
}

@Composable
private fun ForecastPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1
            )
        }
    }
}
