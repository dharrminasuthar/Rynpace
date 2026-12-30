package app.rynpace.github.ui.nutrition

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Biotech
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.local.FastingSessionEntity
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.ProteinEmerald
import kotlinx.coroutines.delay
import java.util.Locale

private data class MicroRowSpec(
    val name: String,
    val value: Double,
    val target: Double,
    val unit: String,
    val isUpperLimit: Boolean = false,
    val evidence: IntakeEvidence = IntakeEvidence.COMPLETE
)

@Composable
fun CronometerMicronutrientsCard(
    micros: MicronutrientTotals,
    modifier: Modifier = Modifier,
    foods: List<app.rynpace.github.data.local.FoodLogEntity> = emptyList()
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    fun label(key: String, amount: Double, unit: String) = when (evidence(foods, key, amount)) {
        IntakeEvidence.UNKNOWN -> "Unknown"
        IntakeEvidence.PARTIAL -> "${amount.prettyAmount()} $unit (partial)"
        IntakeEvidence.COMPLETE -> "${amount.prettyAmount()} $unit"
    }

    val coreDetails = listOf(
        MicroRowSpec("Dietary Fiber", micros.fiberG, 28.0, "g", evidence = evidence(foods, "fiber", micros.fiberG)),
        MicroRowSpec("Saturated Fat (max)", micros.satFatG, 20.0, "g", isUpperLimit = true, evidence = evidence(foods, "satFat", micros.satFatG)),
        MicroRowSpec("Sodium (max)", micros.sodiumMg, 2300.0, "mg", isUpperLimit = true, evidence = evidence(foods, "sodium", micros.sodiumMg))
    )

    val vitamins = listOf(
        MicroRowSpec("Vitamin A", micros.vitaminAMcg, 900.0, "µg RAE", evidence = evidence(foods, "vitaminA", micros.vitaminAMcg)),
        MicroRowSpec("Vitamin C", micros.vitaminCMg, 90.0, "mg", evidence = evidence(foods, "vitaminC", micros.vitaminCMg)),
        MicroRowSpec("Vitamin D", micros.vitaminDMcg, 20.0, "µg", evidence = evidence(foods, "vitaminD", micros.vitaminDMcg)),
        MicroRowSpec("Vitamin B12", micros.vitaminB12Mcg, 2.4, "µg", evidence = evidence(foods, "vitaminB12", micros.vitaminB12Mcg))
    )

    val minerals = listOf(
        MicroRowSpec("Calcium", micros.calciumMg, 1300.0, "mg", evidence = evidence(foods, "calcium", micros.calciumMg)),
        MicroRowSpec("Iron", micros.ironMg, 18.0, "mg", evidence = evidence(foods, "iron", micros.ironMg)),
        MicroRowSpec("Potassium", micros.potassiumMg, 4700.0, "mg", evidence = evidence(foods, "potassium", micros.potassiumMg)),
        MicroRowSpec("Magnesium", micros.magnesiumMg, 420.0, "mg", evidence = evidence(foods, "magnesium", micros.magnesiumMg)),
        MicroRowSpec("Zinc", micros.zincMg, 11.0, "mg", evidence = evidence(foods, "zinc", micros.zincMg))
    )

    val trackedTargets = (vitamins + minerals + coreDetails.first())
    val targetsMetCount = trackedTargets.count { it.value >= it.target }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(16.dp)
                    .testTag("micronutrients_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Biotech,
                            contentDescription = "Micronutrients",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Micronutrients · General Daily Values",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Fiber ${label("fiber", micros.fiberG, "g")} • Sodium ${label("sodium", micros.sodiumMg, "mg")} • $targetsMetCount/${trackedTargets.size} at 100% DV",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse micronutrients" else "Expand micronutrients",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        "US FDA general Daily Values (21 CFR 101.9) for adults and children aged 4+ on a 2,000 kcal reference diet. " +
                            "These values are independent of your profile. Pregnancy, lactation and medical needs may differ. " +
                            "Aim to stay below values marked max. Missing food label data can lower totals.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("Total sugars ${label("sugar", micros.sugarG, "g")} · No Daily Value for total sugars. Added sugars are not measured separately.",
                        style = MaterialTheme.typography.bodySmall)
                    Text("Carbs, Lipids & Electrolytes", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    coreDetails.forEach { MicroNutrientBarRow(it) }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Vitamins", style = MaterialTheme.typography.labelLarge, color = ProteinEmerald)
                    vitamins.forEach { MicroNutrientBarRow(it) }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Minerals", style = MaterialTheme.typography.labelLarge, color = HydrationSky)
                    minerals.forEach { MicroNutrientBarRow(it) }
                }
            }
        }
    }
}

@Composable
private fun MicroNutrientBarRow(spec: MicroRowSpec) {
    if (spec.evidence == IntakeEvidence.UNKNOWN) {
        Text("${spec.name} · Unknown", style = MaterialTheme.typography.bodySmall)
        return
    }
    val pct = ((spec.value / spec.target.coerceAtLeast(0.1)) * 100.0).toInt()
    val progress = (spec.value / spec.target.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
    val barColor = when {
        spec.isUpperLimit && spec.value > spec.target -> FatRose
        spec.isUpperLimit && pct >= 80 -> CarbsAmber
        spec.isUpperLimit -> ProteinEmerald
        pct >= 100 -> ProteinEmerald
        pct >= 40 -> MaterialTheme.colorScheme.primary
        else -> CarbsAmber
    }

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(if (spec.evidence == IntakeEvidence.PARTIAL) "${spec.name} (partial)" else spec.name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = String.format(Locale.US, "%.1f / %s %s (%d%% DV)", spec.value, spec.target.toString().removeSuffix(".0"), spec.unit, pct),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = barColor
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

private data class FastingProtocol(val label: String, val hours: Int)

@Composable
fun IntermittentFastingCard(
    activeFasting: FastingSessionEntity?,
    onStartFasting: (String, Int) -> Unit,
    onEndFasting: () -> Unit,
    modifier: Modifier = Modifier
) {
    val protocols = remember {
        listOf(
            FastingProtocol("14:10", 14),
            FastingProtocol("16:8", 16),
            FastingProtocol("18:6", 18),
            FastingProtocol("20:4", 20)
        )
    }
    var chosenProtocol by remember { mutableStateOf(protocols[1]) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(activeFasting?.id) {
        if (activeFasting != null) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Intermittent Fasting",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text("Intermittent Fasting", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (activeFasting != null) "Active ${activeFasting.protocolLabel} fast"
                            else "Choose a fasting window",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (activeFasting == null) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(protocols) { p ->
                        FilterChip(
                            selected = chosenProtocol == p,
                            onClick = { chosenProtocol = p },
                            label = { Text("${p.label} (${p.hours}h)") }
                        )
                    }
                }
                Button(
                    onClick = { onStartFasting(chosenProtocol.label, chosenProtocol.hours) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("start_fasting_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Start ${chosenProtocol.label} Fast")
                }
            } else {
                val elapsedSec = ((nowMs - activeFasting.startedAtEpochMs) / 1000L).coerceAtLeast(0L)
                val targetSec = activeFasting.targetHours * 3600L
                val remainingSec = (targetSec - elapsedSec).coerceAtLeast(0L)
                val progress = (elapsedSec.toFloat() / targetSec.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                val elapsedHours = elapsedSec / 3600.0
                val stage = when {
                    elapsedHours < 4.0 -> "Digestive Phase"
                    elapsedHours < 12.0 -> "Post-Absorptive Phase"
                    elapsedHours < 16.0 -> "Fat-Burning Zone"
                    else -> "Deep Metabolic / Ketosis"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = formatDurationHms(elapsedSec),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Elapsed • $stage",
                            style = MaterialTheme.typography.labelSmall,
                            color = ProteinEmerald
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (remainingSec == 0L) "Goal Reached!" else formatDurationHms(remainingSec),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Remaining",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )

                OutlinedButton(
                    onClick = onEndFasting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("end_fasting_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("End Fast")
                }
            }
        }
    }
}

private fun formatDurationHms(totalSec: Long): String {
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}

internal enum class IntakeEvidence { UNKNOWN, PARTIAL, COMPLETE }

internal fun evidence(foods: List<app.rynpace.github.data.local.FoodLogEntity>, key: String,
    aggregate: Double = 0.0): IntakeEvidence {
    // Summary-only callers can supply a measured total without detailed diary rows.
    if (foods.isEmpty()) return if (aggregate > 0.0) IntakeEvidence.COMPLETE else IntakeEvidence.UNKNOWN
    val known = foods.count { row ->
        // Historical rows have no presence flags. A stored zero there is inconclusive.
        row.missingFields?.let { key !in it.split(',') } ?: when (key) {
            "fiber" -> row.fiberG > 0
            "satFat" -> row.satFatG > 0
            "sodium" -> row.sodiumMg > 0
            "vitaminA" -> row.vitaminAMcg > 0
            "vitaminC" -> row.vitaminCMg > 0
            "vitaminD" -> row.vitaminDMcg > 0
            "vitaminB12" -> row.vitaminB12Mcg > 0
            "calcium" -> row.calciumMg > 0
            "iron" -> row.ironMg > 0
            "potassium" -> row.potassiumMg > 0
            "magnesium" -> row.magnesiumMg > 0
            "zinc" -> row.zincMg > 0
            "sugar" -> row.sugarG > 0
            else -> false
        }
    }
    return when (known) {
        0 -> IntakeEvidence.UNKNOWN
        foods.size -> IntakeEvidence.COMPLETE
        else -> IntakeEvidence.PARTIAL
    }
}

internal fun missingManualFields(fiber: String, sugar: String, sodium: String) = listOfNotNull(
    "vitaminA,vitaminC,vitaminD,vitaminB12,calcium,iron,potassium,magnesium,zinc,satFat",
    if (fiber.isBlank()) "fiber" else null,
    if (sugar.isBlank()) "sugar" else null,
    if (sodium.isBlank()) "sodium" else null
).joinToString(",")
