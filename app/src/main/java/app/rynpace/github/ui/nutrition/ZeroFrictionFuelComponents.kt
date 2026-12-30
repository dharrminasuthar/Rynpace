package app.rynpace.github.ui.nutrition

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.nutrition.AdaptiveExpenditureEngine
import app.rynpace.github.data.nutrition.MealTextParser
import app.rynpace.github.data.nutrition.OfflineWholeFood
import app.rynpace.github.data.nutrition.ParsedMealItem
import app.rynpace.github.ui.components.tabularNums
import app.rynpace.github.ui.components.tactilePress
import kotlin.math.roundToInt

/**
 * OpenNutrition-inspired zero-friction "Describe Your Meal" sheet.
 * 100% deterministic & offline — zero API keys or network calls needed!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DescribeMealBottomSheet(
    initialSlot: MealSlot,
    onLogItems: (MealSlot, List<ParsedMealItem>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var slot by rememberSaveable { mutableStateOf(initialSlot) }
    var inputText by rememberSaveable { mutableStateOf("") }
    val parsed = remember(inputText) { MealTextParser.parseMealDescription(inputText) }
    val totalKcal = parsed.sumOf { it.calories }.roundToInt()
    val totalP = parsed.sumOf { it.proteinG }.roundToInt()
    val totalC = parsed.sumOf { it.carbsG }.roundToInt()
    val totalF = parsed.sumOf { it.fatG }.roundToInt()

    val quickExamples = listOf(
        "2 eggs, a banana and 200g greek yogurt",
        "150g chicken breast, 1 cup brown rice and broccoli",
        "80g oats, 1 scoop whey protein and 1 tbsp peanut butter",
        "100g paneer, 2 roti and 1 cup dal"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("describe_meal_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Describe Your Meal",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Offline instant parser — type natural foods, weights, or portions",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MealSlot.entries) { candidate ->
                    FilterChip(
                        selected = slot == candidate,
                        onClick = { slot = candidate },
                        label = { Text(candidate.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it.take(280) },
                label = { Text("e.g. 2 eggs, a banana and 200g greek yogurt") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("describe_meal_input")
            )

            if (inputText.isBlank()) {
                Text(
                    text = "Tap an example to try:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(quickExamples) { sample ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.clickable { inputText = sample }
                        ) {
                            Text(
                                text = sample,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            if (parsed.isNotEmpty()) {
                val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = inks.proteinInk.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, inks.proteinInk.copy(alpha = 0.32f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${parsed.size} items matched",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = inks.proteinInk
                        )
                        Text(
                            text = "$totalKcal kcal · P ${totalP}g · C ${totalC}g · F ${totalF}g",
                            style = MaterialTheme.typography.labelMedium.tabularNums().copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    parsed.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.matchedFood.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.quantityLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "${item.calories.roundToInt()} kcal · ${item.proteinG.roundToInt()}g P",
                                    style = MaterialTheme.typography.labelMedium.tabularNums().copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (parsed.isNotEmpty()) {
                        onLogItems(slot, parsed)
                        onDismiss()
                    }
                },
                enabled = parsed.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .tactilePress(0.96f)
                    .testTag("describe_meal_log_all_btn")
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (parsed.isEmpty()) "Type foods above to log"
                    else "Log ${parsed.size} Item${if (parsed.size == 1) "" else "s"} ($totalKcal kcal)"
                )
            }
        }
    }
}

/**
 * Compact Fuel Diary power card:
 * - 4 Daily Protein Feeding Dots (B / L / D / S hitting 25g+ protein)
 * - "Left Over" budget + 1-tap "What Fits Now" high-protein-per-100-kcal chips
 * - Quick entry to "Describe Meal" and "Nutrition Insights & Strength-on-Diet"
 */
@Composable
fun WhatFitsNowAndProteinDotsCard(
    todayLogs: List<FoodLogEntity>,
    remainingKcal: Int,
    remainingProteinG: Int,
    activeSlot: MealSlot,
    onQuickLogWholeFood: (OfflineWholeFood, Double, MealSlot) -> Unit,
    onOpenDescribeMeal: () -> Unit,
    onOpenNutritionLab: () -> Unit,
    modifier: Modifier = Modifier,
    hasConfiguredTargets: Boolean = true
) {
    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    val feedings = remember(todayLogs) { AdaptiveExpenditureEngine.evaluateProteinFeedings(todayLogs) }
    val suggestions = remember(remainingKcal, remainingProteinG, hasConfiguredTargets) {
        if (hasConfiguredTargets) MealTextParser.whatFitsNow(remainingKcal, remainingProteinG, limit = 5)
        else emptyList()
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("fuel_what_fits_now_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Protein Feedings · ${feedings.slotsHit}/${feedings.totalSlots} hit",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = if (hasConfiguredTargets) {
                            "Left over: ${remainingKcal.coerceAtLeast(0)} kcal · ${remainingProteinG.coerceAtLeast(0)}g protein"
                        } else {
                            "Set nutrition targets in Profile to unlock remaining budget picks"
                        },
                        style = MaterialTheme.typography.labelSmall.tabularNums(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MealSlot.entries.forEach { slot ->
                        val grams = feedings.perSlotProteinG[slot] ?: 0
                        val hit = grams >= feedings.thresholdG
                        val short = slot.name.first().toString()
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    if (hit) inks.proteinInk
                                    else MaterialTheme.colorScheme.surfaceVariant
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = short,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (hit) inks.onProteinFill else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (suggestions.isNotEmpty()) {
                Text(
                    text = "What fits now (highest protein per 100 kcal)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(suggestions, key = { it.first.id }) { (food, grams) ->
                        val kcal = (food.kcalPer100g * grams / 100.0).roundToInt()
                        val prot = (food.proteinPer100g * grams / 100.0).roundToInt()
                        Surface(
                            onClick = { onQuickLogWholeFood(food, grams, activeSlot) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tactilePress(0.95f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Column {
                                    Text(
                                        text = food.name,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "$kcal kcal · ${prot}g P",
                                        style = MaterialTheme.typography.labelSmall.tabularNums(),
                                        color = inks.proteinInk
                                    )
                                }
                                Icon(Icons.Default.Add, contentDescription = "Log ${food.name}", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenDescribeMeal,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("fuel_describe_meal_btn"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Describe Meal", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onOpenNutritionLab,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("fuel_open_nutrition_lab_btn"),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Insights, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Diet & Minerals", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * Nutrition Intelligence Lab Modal:
 * 1) Strength-on-This-Diet unified correlation (Gym + Nutrition together!)
 * 2) 8-Week Behavioral Patterns (Weekend drift, Breakfast protein %, Top 3 foods, Fiber)
 * 3) Elemental Mineral Converter + Honest "Good Sources" from user's own staples first
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NutritionIntelligenceLabSheet(
    recentLogs: List<FoodLogEntity>,
    workoutSessions: List<WorkoutSessionWithSets>,
    avgDailyIntakeKcal: Int,
    estimatedTdeeKcal: Int,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val correlation = remember(workoutSessions, avgDailyIntakeKcal, estimatedTdeeKcal) {
        AdaptiveExpenditureEngine.correlateStrengthOnDiet(
            sessions = workoutSessions,
            avgDailyIntakeKcal = avgDailyIntakeKcal,
            estimatedTdeeKcal = estimatedTdeeKcal
        )
    }
    val patterns = remember(recentLogs) { AdaptiveExpenditureEngine.analyzeBehavioralPatterns(recentLogs) }
    val recentNames = remember(recentLogs) { recentLogs.map { it.name }.toSet() }
    var selectedNutrient by rememberSaveable { mutableStateOf("Iron") }
    var compoundName by rememberSaveable { mutableStateOf("Magnesium Glycinate") }
    var compoundDoseText by rememberSaveable { mutableStateOf("400") }
    val (elementalMg, compoundLabel) = remember(compoundName, compoundDoseText) {
        AdaptiveExpenditureEngine.elementalMineralMg(compoundName, compoundDoseText.toDoubleOrNull() ?: 400.0)
    }
    val sources = remember(selectedNutrient, recentNames) {
        AdaptiveExpenditureEngine.suggestGoodSources(selectedNutrient, recentNames)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
                .testTag("nutrition_intelligence_lab_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Nutrition & Lifestyle Lab",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Strength & Patterns") })
                FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Minerals & Sources") })
            }

            val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
            if (tab == 0) {
                val badgeColor = when (correlation.statusBadge) {
                    "Deficit Too Steep" -> inks.fatInk
                    "Cutting Cleanly", "Lean Gain Working" -> inks.proteinInk
                    else -> inks.hydrationInk
                }
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.Bolt, null, tint = badgeColor, modifier = Modifier.size(18.dp))
                                Text("Strength on This Diet", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            }
                            Surface(shape = RoundedCornerShape(999.dp), color = badgeColor.copy(alpha = 0.16f)) {
                                Text(
                                    text = correlation.statusBadge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(correlation.plainEnglishInsight, style = MaterialTheme.typography.bodySmall)
                    }
                }

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("8-Week Behavioral Patterns", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        patterns.highlights.forEach { line ->
                            Text("• $line", style = MaterialTheme.typography.bodySmall)
                        }
                        if (patterns.topCalorieFoods.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            Text(
                                text = "Top calorie staples: " + patterns.topCalorieFoods.joinToString { "${it.first} (${it.second} kcal)" },
                                style = MaterialTheme.typography.labelSmall.tabularNums(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Medication, null, tint = inks.carbsInk, modifier = Modifier.size(18.dp))
                            Text("Elemental Supplement Calculator", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("Magnesium Glycinate", "Magnesium Citrate", "Calcium Citrate", "Iron Bisglycinate", "Zinc Picolinate")) { form ->
                                FilterChip(
                                    selected = compoundName == form,
                                    onClick = { compoundName = form },
                                    label = { Text(form) }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = compoundDoseText,
                                onValueChange = { compoundDoseText = it.filter(Char::isDigit).take(4) },
                                label = { Text("Compound (mg)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            Column(modifier = Modifier.weight(1.2f)) {
                                Text(
                                    text = "${elementalMg} mg elemental",
                                    style = MaterialTheme.typography.titleMedium.tabularNums().copy(fontWeight = FontWeight.Bold),
                                    color = inks.proteinInk
                                )
                                Text(
                                    text = compoundLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Text("Honest Good Sources (your logged staples first)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("Iron", "Calcium", "Potassium", "Magnesium", "Vitamin C", "Fiber")) { nutrient ->
                        FilterChip(
                            selected = selectedNutrient == nutrient,
                            onClick = { selectedNutrient = nutrient },
                            label = { Text(nutrient) }
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sources.forEach { src ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (src.fromUserHistory) "★ ${src.foodName}" else src.foodName,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = if (src.fromUserHistory) FontWeight.Bold else FontWeight.Normal
                                )
                            )
                            Text(
                                text = src.amountPer100gLabel,
                                style = MaterialTheme.typography.labelSmall.tabularNums(),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
