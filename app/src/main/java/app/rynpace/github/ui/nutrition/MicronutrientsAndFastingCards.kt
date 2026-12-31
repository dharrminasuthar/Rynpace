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
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.Surface
import androidx.compose.ui.text.style.TextOverflow
import app.rynpace.github.data.local.FastingSessionEntity
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.nutrition.AminoAcidStatusRow
import app.rynpace.github.data.nutrition.AminoConfidence
import app.rynpace.github.data.nutrition.FoodQualityAndMicrosEngine
import app.rynpace.github.data.nutrition.MicronutrientAndAminoEngine
import app.rynpace.github.data.nutrition.NutrientGroup
import app.rynpace.github.ui.components.tabularNums
import app.rynpace.github.ui.theme.RynpaceTheme
import kotlinx.coroutines.delay
import java.util.Locale

private data class MicroRowSpec(
    val name: String,
    val value: Double,
    val target: Double,
    val unit: String,
    val isUpperLimit: Boolean = false,
    val upperLimit: Double? = null,
    val evidence: IntakeEvidence = IntakeEvidence.COMPLETE
)

@Composable
fun EssentialAminoAcidsCard(
    foods: List<FoodLogEntity>,
    weightKg: Double = 75.0,
    isFemale: Boolean = false,
    ageYears: Int = 30,
    modifier: Modifier = Modifier
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    val summary = remember(foods, weightKg, isFemale, ageYears) {
        MicronutrientAndAminoEngine.analyzeDaily(
            foods = FoodQualityAndMicrosEngine.toNutrientInputs(foods),
            weightKg = weightKg,
            isFemale = isFemale,
            ageYears = ageYears
        )
    }
    val inks = RynpaceTheme.colors
    val hasMeasuredAminos = foods.isNotEmpty() && summary.aminoConfidence != AminoConfidence.UNKNOWN
    val completenessColor = when {
        !hasMeasuredAminos -> MaterialTheme.colorScheme.onSurfaceVariant
        summary.proteinCompletenessPct >= 90 -> inks.proteinInk
        summary.proteinCompletenessPct >= 60 -> inks.hydrationInk
        else -> inks.carbsInk
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("essential_amino_acids_card"),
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
                    .testTag("essential_amino_acids_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(completenessColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.FitnessCenter,
                            contentDescription = "Essential Amino Acids",
                            tint = completenessColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Essential Amino Acids (9)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = completenessColor.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = if (hasMeasuredAminos) "${summary.proteinCompletenessPct}%" else "—",
                                    style = MaterialTheme.typography.labelSmall.tabularNums().copy(fontWeight = FontWeight.Bold),
                                    color = completenessColor,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = if (hasMeasuredAminos) {
                                "${summary.aminoConfidence.label} • WHO target for ${weightKg.toInt()} kg"
                            } else {
                                "WHO/FAO body-weight targets (${weightKg.toInt()} kg)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse amino acids" else "Expand amino acids",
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
                    if (!hasMeasuredAminos) {
                        Text(
                            text = "Log whole foods or packaged proteins to track all 9 essential amino acids, BCAAs, and per-meal Leucine MPS triggers (≥2.5 g/meal). Calorie-only Quick Adds stay unestimated.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AminoStatPill(
                                label = "Leucine",
                                value = "${summary.leucineGrams} g",
                                accent = inks.proteinInk,
                                modifier = Modifier.weight(1f)
                            )
                            AminoStatPill(
                                label = "Total BCAAs",
                                value = "${summary.bcaaGrams} g",
                                accent = inks.hydrationInk,
                                modifier = Modifier.weight(1f)
                            )
                            AminoStatPill(
                                label = "MPS Meals",
                                value = "${summary.mpsMealsHitCount} hit",
                                accent = if (summary.mpsMealsHitCount > 0) inks.proteinInk else inks.carbsInk,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        summary.aminoAcids.forEach { row ->
                            AminoAcidBarRow(row = row)
                        }

                        summary.complementaryPairingTip?.let { tip ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = inks.carbsInk.copy(alpha = 0.10f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tip,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AminoStatPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.10f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.tabularNums().copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AminoAcidBarRow(row: AminoAcidStatusRow) {
    val inks = RynpaceTheme.colors
    val barColor = when {
        row.percent >= 100 -> inks.proteinInk
        row.percent >= 50 -> inks.hydrationInk
        else -> inks.carbsInk
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (row.isBcaa) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = inks.hydrationInk.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "BCAA",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = inks.hydrationInk,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = String.format(Locale.US, "%.0f / %.0f mg (%d%%)", row.consumedMg, row.targetMg, row.percent),
                style = MaterialTheme.typography.labelSmall.tabularNums().copy(fontWeight = FontWeight.SemiBold),
                color = barColor
            )
        }
        LinearProgressIndicator(
            progress = { row.progressFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

@Composable
fun CronometerMicronutrientsCard(
    micros: MicronutrientTotals,
    modifier: Modifier = Modifier,
    foods: List<FoodLogEntity> = emptyList(),
    weightKg: Double = 75.0,
    isFemale: Boolean = false,
    ageYears: Int = 30
) {
    var expanded by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val inks = RynpaceTheme.colors
    fun label(key: String, amount: Double, unit: String) = when (evidence(foods, key, amount)) {
        IntakeEvidence.UNKNOWN -> "Unknown"
        IntakeEvidence.PARTIAL -> "${amount.prettyAmount()} $unit (partial)"
        IntakeEvidence.COMPLETE -> "${amount.prettyAmount()} $unit"
    }

    val usePersonalized24 = foods.isNotEmpty()
    val daily24 = remember(foods, weightKg, isFemale, ageYears) {
        if (usePersonalized24) {
            MicronutrientAndAminoEngine.analyzeDaily(
                foods = FoodQualityAndMicrosEngine.toNutrientInputs(foods),
                weightKg = weightKg,
                isFemale = isFemale,
                ageYears = ageYears
            )
        } else null
    }

    val coreDetails = if (daily24 != null) {
        daily24.micronutrients.filter { it.group == NutrientGroup.LIPIDS_FIBER }.map { row ->
            val ev = if (row.key in setOf("fiber", "sodium")) evidence(foods, row.key, row.consumed) else IntakeEvidence.COMPLETE
            MicroRowSpec(row.name, row.consumed, row.target, row.unit, isUpperLimit = row.isUpperLimitOnly, upperLimit = row.upperLimit, evidence = if (row.consumed > 0.0) IntakeEvidence.COMPLETE else ev)
        } + MicroRowSpec("Saturated Fat (max)", micros.satFatG, 20.0, "g", isUpperLimit = true, upperLimit = 20.0, evidence = evidence(foods, "satFat", micros.satFatG))
    } else {
        listOf(
            MicroRowSpec("Dietary Fiber", micros.fiberG, 28.0, "g", evidence = evidence(foods, "fiber", micros.fiberG)),
            MicroRowSpec("Saturated Fat (max)", micros.satFatG, 20.0, "g", isUpperLimit = true, upperLimit = 20.0, evidence = evidence(foods, "satFat", micros.satFatG)),
            MicroRowSpec("Sodium (max)", micros.sodiumMg, 2300.0, "mg", isUpperLimit = true, upperLimit = 2300.0, evidence = evidence(foods, "sodium", micros.sodiumMg))
        )
    }

    val vitamins = if (daily24 != null) {
        daily24.micronutrients.filter { it.group == NutrientGroup.VITAMINS }.map { row ->
            MicroRowSpec(row.name, row.consumed, row.target, row.unit, upperLimit = row.upperLimit, evidence = if (row.consumed > 0.0) IntakeEvidence.COMPLETE else evidence(foods, row.key, row.consumed))
        }
    } else {
        listOf(
            MicroRowSpec("Vitamin A", micros.vitaminAMcg, 900.0, "µg RAE", evidence = evidence(foods, "vitaminA", micros.vitaminAMcg)),
            MicroRowSpec("Vitamin C", micros.vitaminCMg, 90.0, "mg", evidence = evidence(foods, "vitaminC", micros.vitaminCMg)),
            MicroRowSpec("Vitamin D", micros.vitaminDMcg, 20.0, "µg", evidence = evidence(foods, "vitaminD", micros.vitaminDMcg)),
            MicroRowSpec("Vitamin B12", micros.vitaminB12Mcg, 2.4, "µg", evidence = evidence(foods, "vitaminB12", micros.vitaminB12Mcg))
        )
    }

    val minerals = if (daily24 != null) {
        daily24.micronutrients.filter { it.group == NutrientGroup.MINERALS }.map { row ->
            MicroRowSpec(row.name, row.consumed, row.target, row.unit, upperLimit = row.upperLimit, evidence = if (row.consumed > 0.0) IntakeEvidence.COMPLETE else evidence(foods, row.key, row.consumed))
        }
    } else {
        listOf(
            MicroRowSpec("Calcium", micros.calciumMg, 1300.0, "mg", evidence = evidence(foods, "calcium", micros.calciumMg)),
            MicroRowSpec("Iron", micros.ironMg, 18.0, "mg", evidence = evidence(foods, "iron", micros.ironMg)),
            MicroRowSpec("Potassium", micros.potassiumMg, 4700.0, "mg", evidence = evidence(foods, "potassium", micros.potassiumMg)),
            MicroRowSpec("Magnesium", micros.magnesiumMg, 420.0, "mg", evidence = evidence(foods, "magnesium", micros.magnesiumMg)),
            MicroRowSpec("Zinc", micros.zincMg, 11.0, "mg", evidence = evidence(foods, "zinc", micros.zincMg))
        )
    }

    val trackedTargets = (vitamins + minerals + coreDetails.filter { !it.isUpperLimit })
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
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
                            text = if (usePersonalized24) "Micronutrients (24) · Personalized DRI" else "Micronutrients · General Daily Values",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Fiber ${label("fiber", micros.fiberG, "g")} • Sodium ${label("sodium", micros.sodiumMg, "mg")} • $targetsMetCount/${trackedTargets.size} at 100%",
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
                        if (usePersonalized24) {
                            "NIH DRI targets personalized for your profile (${if (isFemale) "Female" else "Male"}, age $ageYears). Whole foods enrich all 24 vitamins & minerals from USDA reference tables; stay below max limits."
                        } else {
                            "US FDA general Daily Values (21 CFR 101.9) for adults and children aged 4+ on a 2,000 kcal reference diet. Aim to stay below values marked max."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Total sugars ${label("sugar", micros.sugarG, "g")} · No Daily Value for total sugars.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("Omega-3, Fiber & Limits", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    coreDetails.forEach { MicroNutrientBarRow(it) }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Vitamins (${vitamins.size})", style = MaterialTheme.typography.labelLarge, color = inks.proteinInk)
                    vitamins.forEach { MicroNutrientBarRow(it) }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text("Minerals (${minerals.size})", style = MaterialTheme.typography.labelLarge, color = inks.hydrationInk)
                    minerals.forEach { MicroNutrientBarRow(it) }
                }
            }
        }
    }
}

@Composable
private fun MicroNutrientBarRow(spec: MicroRowSpec) {
    val inks = RynpaceTheme.colors
    if (spec.evidence == IntakeEvidence.UNKNOWN) {
        Text("${spec.name} · Unknown", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val pct = ((spec.value / spec.target.coerceAtLeast(0.1)) * 100.0).toInt()
    val progress = (spec.value / spec.target.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
    val overUl = spec.upperLimit != null && spec.value > spec.upperLimit
    val barColor = when {
        overUl || (spec.isUpperLimit && spec.value > spec.target) -> inks.fatInk
        spec.isUpperLimit && pct >= 80 -> inks.carbsInk
        spec.isUpperLimit -> inks.proteinInk
        pct >= 100 -> inks.proteinInk
        pct >= 40 -> MaterialTheme.colorScheme.primary
        else -> inks.carbsInk
    }

    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val suffix = when {
                overUl && !spec.isUpperLimit -> " (above UL)"
                spec.evidence == IntakeEvidence.PARTIAL -> " (partial)"
                else -> ""
            }
            Text("${spec.name}$suffix", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = String.format(Locale.US, "%.1f / %s %s (%d%% DV)", spec.value, spec.target.toString().removeSuffix(".0"), spec.unit, pct),
                style = MaterialTheme.typography.labelSmall.tabularNums().copy(fontWeight = FontWeight.SemiBold),
                color = barColor
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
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
                            color = RynpaceTheme.colors.proteinInk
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
