package app.rynpace.github.sharedui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.data.nutrition.MealTextParser
import app.rynpace.github.shared.RynpaceSharedApi
import app.rynpace.github.shared.store.RynpaceDiaryState
import app.rynpace.github.shared.store.RynpaceDiaryStore
import app.rynpace.github.sharedui.theme.LocalRynpaceColors
import kotlin.math.roundToInt

internal fun formatOneDecimal(value: Double): String {
    val tenths = (value * 10.0).roundToInt()
    val whole = tenths / 10
    val frac = kotlin.math.abs(tenths % 10)
    return "$whole.$frac"
}

internal fun formatWeight(kg: Double, usePounds: Boolean): String {
    return if (usePounds) {
        "${formatOneDecimal(kg * 2.20462)} lb"
    } else {
        "${formatOneDecimal(kg)} kg"
    }
}

@Composable
fun TodayTab(
    state: RynpaceDiaryState,
    store: RynpaceDiaryStore,
    onJumpToTrain: () -> Unit,
    onJumpToFuel: () -> Unit,
) {
    val c = LocalRynpaceColors.current
    val calProgress = (state.consumedCalories.toFloat() / state.effectiveCalorieTarget.coerceAtLeast(1)).coerceIn(0f, 1f)
    val proteinProgress = (state.consumedProteinG.toFloat() / state.proteinTargetG.coerceAtLeast(1)).coerceIn(0f, 1f)
    val waterProgress = (state.waterMl.toFloat() / state.waterTargetMl.coerceAtLeast(1)).coerceIn(0f, 1f)
    val stepProgress = (state.stepsToday.toFloat() / state.stepTarget.coerceAtLeast(1)).coerceIn(0f, 1f)

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(c.canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = RynpaceSharedApi.platformSummary().uppercase(),
                    color = c.plasma,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                )
                Text(
                    text = "Today",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = c.inkPrimary,
                )
            }
        }

        // Unified Activity Rings Hero Card
        item {
            RynpaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Box(
                        modifier = Modifier.size(136.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 11.dp.toPx()
                            val gap = 4.dp.toPx()
                            val rings = listOf(
                                Triple(calProgress, c.plasma, 0f),
                                Triple(proteinProgress, c.proteinInk, stroke + gap),
                                Triple(waterProgress, c.hydrationInk, (stroke + gap) * 2),
                                Triple(stepProgress, c.carbsInk, (stroke + gap) * 3),
                            )
                            rings.forEach { (progress, color, inset) ->
                                val d = size.minDimension - inset * 2 - stroke
                                if (d > 8f) {
                                    val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
                                    val arcSize = Size(d, d)
                                    drawArc(
                                        color = color.copy(alpha = 0.16f),
                                        startAngle = -90f,
                                        sweepAngle = 360f,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                                    )
                                    drawArc(
                                        color = color,
                                        startAngle = -90f,
                                        sweepAngle = (progress * 360f).coerceAtLeast(if (progress > 0f) 8f else 0f),
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                                    )
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${state.readinessScore}",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = c.inkPrimary,
                            )
                            Text(
                                text = "READY",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = c.proteinInk,
                                letterSpacing = 0.8.sp,
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RingLegendRow("Calories", "${state.consumedCalories} / ${state.effectiveCalorieTarget}", c.plasma)
                        RingLegendRow("Protein", "${state.consumedProteinG.roundToInt()}g / ${state.proteinTargetG}g", c.proteinInk)
                        RingLegendRow("Water", "${state.waterMl} / ${state.waterTargetMl} mL", c.hydrationInk)
                        RingLegendRow("Steps", "${state.stepsToday} / ${state.stepTarget}", c.carbsInk)
                    }
                }
            }
        }

        // Quick Actions Row
        item {
            RynpaceCard {
                Text(
                    text = "Quick Log",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = c.inkPrimary,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { store.addWater(250) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        border = BorderStroke(1.dp, c.border),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("+250 mL", color = c.hydrationInk, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = { store.updateDailyVitals(steps = state.stepsToday + 1000) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        border = BorderStroke(1.dp, c.border),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("+1k Steps", color = c.carbsInk, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Button(
                        onClick = onJumpToFuel,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("+ Meal", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        // Readiness & Training Snapshot
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RynpaceCard(modifier = Modifier.weight(1f)) {
                    Text("SLEEP & RHR", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = c.inkSecondary)
                    Spacer(Modifier.height(4.dp))
                    Text("${formatOneDecimal(state.sleepHours)} h", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = c.inkPrimary)
                    Text("${state.restingHrBpm} bpm resting", fontSize = 12.sp, color = c.proteinInk)
                }
                RynpaceCard(modifier = Modifier.weight(1f)) {
                    Text("TODAY TRAINING", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = c.inkSecondary)
                    Spacer(Modifier.height(4.dp))
                    Text("${state.workoutSets.size} sets", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = c.inkPrimary)
                    Text("${formatWeight(state.totalVolumeKg, state.usePounds)} vol", fontSize = 12.sp, color = c.plasma)
                }
            }
        }

        item {
            Button(
                onClick = onJumpToTrain,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.plasmaDeep),
            ) {
                Text("Open Workout Logger & 49-Exercise Catalog", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun FuelTab(
    state: RynpaceDiaryState,
    store: RynpaceDiaryStore,
) {
    val c = LocalRynpaceColors.current
    var mealText by rememberSaveable { mutableStateOf("2 eggs, a banana and 200g greek yogurt") }
    var selectedSlot by rememberSaveable { mutableStateOf("Breakfast") }
    var feedback by remember { mutableStateOf<String?>(null) }

    val previewItems = remember(mealText) { MealTextParser.parseMealDescription(mealText) }
    val previewKcal = previewItems.sumOf { it.calories }.roundToInt()
    val previewProtein = previewItems.sumOf { it.proteinG }.roundToInt()

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(c.canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("OFFLINE NUTRITION DIARY", color = c.plasma, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("Fuel", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = c.inkPrimary)
            }
        }

        // Macro Summary Card
        item {
            RynpaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column {
                        Text("${state.consumedCalories} kcal", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = c.inkPrimary)
                        Text(
                            text = "${state.remainingCalories} kcal remaining of ${state.effectiveCalorieTarget}",
                            fontSize = 12.sp,
                            color = c.inkSecondary,
                        )
                    }
                    Text(
                        text = "${state.waterMl} mL",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.hydrationInk,
                    )
                }
                Spacer(Modifier.height(14.dp))
                MacroBarRow("Protein", state.consumedProteinG, state.proteinTargetG, c.proteinInk)
                Spacer(Modifier.height(8.dp))
                MacroBarRow("Carbs", state.consumedCarbsG, state.carbsTargetG, c.carbsInk)
                Spacer(Modifier.height(8.dp))
                MacroBarRow("Fat", state.consumedFatG, state.fatTargetG, c.fatInk)
            }
        }

        // Offline Describe-Your-Meal Logger
        item {
            RynpaceCard {
                Text(
                    text = "Describe Your Meal (100% Offline)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = c.inkPrimary,
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("Breakfast", "Lunch", "Dinner", "Snack")) { slot ->
                        FilterChip(
                            selected = selectedSlot == slot,
                            onClick = { selectedSlot = slot },
                            label = { Text(slot) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = c.plasma.copy(alpha = 0.2f),
                                selectedLabelColor = c.inkPrimary,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = mealText,
                    onValueChange = {
                        mealText = it
                        feedback = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("e.g. 200g chicken breast, 1 cup rice, broccoli") },
                    maxLines = 3,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (previewItems.isNotEmpty()) {
                            "${previewItems.size} item(s) · $previewKcal kcal · ${previewProtein}g P"
                        } else {
                            "Type everyday foods to parse offline"
                        },
                        fontSize = 12.sp,
                        color = c.inkSecondary,
                    )
                    Button(
                        onClick = {
                            val count = store.logMealFromText(mealText, mealSlot = selectedSlot)
                            feedback = if (count > 0) {
                                mealText = ""
                                "Logged $count item(s) to $selectedSlot"
                            } else {
                                "No matching whole foods found — try e.g. '2 eggs, oats'"
                            }
                        },
                        enabled = previewItems.isNotEmpty(),
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                    ) {
                        Text("Log Meal", fontWeight = FontWeight.Bold)
                    }
                }
                feedback?.let { msg ->
                    Spacer(Modifier.height(6.dp))
                    Text(msg, fontSize = 12.sp, color = c.proteinInk, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Logged Foods List
        item {
            Text(
                text = "Today's Diary (${state.foods.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = c.inkPrimary,
            )
        }

        if (state.foods.isEmpty()) {
            item {
                RynpaceCard {
                    Text(
                        text = "No meals logged yet today. Try the offline parser above or tap a quick staple below.",
                        color = c.inkSecondary,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { store.logMealFromText("3 eggs and 2 slices whole wheat bread", "Breakfast") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("+ Eggs & Toast", color = c.inkPrimary, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { store.logMealFromText("200g chicken breast and 1 cup rice", "Lunch") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("+ Chicken & Rice", color = c.inkPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }
        } else {
            items(state.foods, key = { it.id }) { food ->
                RynpaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(food.name, fontWeight = FontWeight.Bold, color = c.inkPrimary, fontSize = 15.sp)
                            Text(
                                text = "${food.mealSlot} · ${food.quantityLabel} · P ${food.proteinG.roundToInt()}g · C ${food.carbsG.roundToInt()}g · F ${food.fatG.roundToInt()}g",
                                fontSize = 12.sp,
                                color = c.inkSecondary,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${food.calories} kcal", fontWeight = FontWeight.Bold, color = c.plasma, fontSize = 14.sp)
                            TextButton(
                                onClick = { store.deleteFood(food.id) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Remove", fontSize = 12.sp, color = c.inkSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RynpaceCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val c = LocalRynpaceColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun RingLegendRow(label: String, value: String, color: Color) {
    val c = LocalRynpaceColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(color))
        Column {
            Text(label, fontSize = 11.sp, color = c.inkSecondary, fontWeight = FontWeight.SemiBold)
            Text(value, fontSize = 13.sp, color = c.inkPrimary, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MacroBarRow(label: String, current: Double, target: Int, color: Color) {
    val c = LocalRynpaceColors.current
    val progress = (current.toFloat() / target.coerceAtLeast(1)).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.inkPrimary)
            Text("${current.roundToInt()}g / ${target}g", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(99.dp)),
            color = color,
            trackColor = color.copy(alpha = 0.16f),
        )
    }
}
