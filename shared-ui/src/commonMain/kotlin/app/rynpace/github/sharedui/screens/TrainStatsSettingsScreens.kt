package app.rynpace.github.sharedui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.data.workout.ProgressionEngine
import app.rynpace.github.shared.RynpaceSharedApi
import app.rynpace.github.shared.engines.GoalMode
import app.rynpace.github.shared.engines.SharedAdaptiveTdeeEngine
import app.rynpace.github.shared.engines.SharedTrendPoint
import app.rynpace.github.shared.platform.RynpacePlatformBridge
import app.rynpace.github.shared.store.RynpaceDiaryState
import app.rynpace.github.shared.store.RynpaceDiaryStore
import app.rynpace.github.shared.store.SharedExerciseCatalog
import app.rynpace.github.shared.sync.SharedLanSyncProtocol
import app.rynpace.github.sharedui.components.Interactive3DAnatomyCard
import app.rynpace.github.sharedui.theme.LocalRynpaceColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun TrainTab(
    state: RynpaceDiaryState,
    store: RynpaceDiaryStore,
    bridge: RynpacePlatformBridge,
) {
    val c = LocalRynpaceColors.current
    var selectedExerciseId by rememberSaveable { mutableStateOf(SharedExerciseCatalog.CORE_STAPLES.first().id) }
    var workingWeightKg by rememberSaveable { mutableDoubleStateOf(80.0) }
    var reps by rememberSaveable { mutableIntStateOf(8) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedSplit by rememberSaveable { mutableStateOf("All") }
    var selectedEquipment by rememberSaveable { mutableStateOf("All") }
    var activeRoutineId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showWarmups by rememberSaveable { mutableStateOf(false) }
    var restSecondsRemaining by rememberSaveable { mutableIntStateOf(0) }

    // Cardio logger state
    var cardioModality by rememberSaveable { mutableStateOf("Run") }
    var cardioMinutes by rememberSaveable { mutableIntStateOf(25) }
    var cardioDistanceKm by rememberSaveable { mutableDoubleStateOf(4.0) }
    var cardioIntervals by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(restSecondsRemaining) {
        if (restSecondsRemaining > 0) {
            delay(1000L)
            restSecondsRemaining -= 1
        }
    }

    val selectedExercise = remember(selectedExerciseId) {
        SharedExerciseCatalog.findById(selectedExerciseId) ?: SharedExerciseCatalog.CORE_STAPLES.first()
    }
    val oneRm = remember(workingWeightKg, reps) {
        ProgressionEngine.estimateEnsemble1Rm(workingWeightKg, reps)
    }
    val plates = remember(workingWeightKg, state.usePounds) {
        ProgressionEngine.calculatePlates(workingWeightKg, state.weightUnit, barWeightKg = 20.0)
    }
    val warmups = remember(workingWeightKg, state.usePounds) {
        SharedAdaptiveTdeeEngine.generateWarmupSets(workingWeightKg, state.usePounds)
    }
    val filteredCatalog = remember(searchQuery, selectedSplit, selectedEquipment) {
        SharedExerciseCatalog.search(
            query = searchQuery,
            splitFilter = selectedSplit,
            equipmentFilter = selectedEquipment,
            includeFullCatalog = true,
        )
    }
    val activeRoutine = remember(activeRoutineId, state.routines) {
        state.routines.firstOrNull { it.id == activeRoutineId }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(c.canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("STRENGTH, CARDIO & FORM LIBRARY", color = c.plasma, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("Train", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = c.inkPrimary)
            }
        }

        // PR Celebration Banner
        if (state.lastPrBanner.isNotBlank()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = c.proteinInk.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, c.proteinInk.copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("PERSONAL RECORD", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = c.proteinInk, letterSpacing = 1.sp)
                            Text(state.lastPrBanner, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.inkPrimary)
                        }
                        TextButton(onClick = { store.dismissPrBanner() }) {
                            Text("Dismiss", fontSize = 12.sp, color = c.proteinInk, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Saved Routines / Split Templates
        item {
            RynpaceCard {
                Text("Training Splits & Routines", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.routines, key = { it.id }) { routine ->
                        FilterChip(
                            selected = activeRoutineId == routine.id,
                            onClick = {
                                if (activeRoutineId == routine.id) {
                                    activeRoutineId = null
                                } else {
                                    activeRoutineId = routine.id
                                    routine.exerciseIds.firstOrNull()?.let { selectedExerciseId = it }
                                }
                            },
                            label = { Text("${routine.name} (${routine.dayLabel})", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = c.plasma.copy(alpha = 0.2f),
                                selectedLabelColor = c.inkPrimary,
                            ),
                        )
                    }
                }
                activeRoutine?.let { routine ->
                    Spacer(Modifier.height(8.dp))
                    Text("Tap exercise in ${routine.name}:", fontSize = 11.sp, color = c.inkSecondary, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(routine.exerciseIds, key = { "${routine.id}_$it" }) { exId ->
                            val item = SharedExerciseCatalog.findById(exId)
                            if (item != null) {
                                FilterChip(
                                    selected = selectedExerciseId == item.id,
                                    onClick = { selectedExerciseId = item.id },
                                    label = { Text(item.name, fontSize = 11.sp) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Interactive 360-degree Muscle Anatomy & Rep Tempo Viewer
        item {
            Interactive3DAnatomyCard(
                exerciseName = selectedExercise.name,
                primaryMuscleLabel = selectedExercise.primaryMuscles.firstOrNull() ?: selectedExercise.split,
                formCue = selectedExercise.formCue,
            )
        }

        // Active Set Logger + Live 1RM + Plate Loader + Warm-up Generator + Rest Timer
        item {
            RynpaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(selectedExercise.name, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = c.inkPrimary)
                        Text(
                            text = "${selectedExercise.muscleGroup} · ${selectedExercise.equipment} · ${selectedExercise.difficulty}",
                            fontSize = 12.sp,
                            color = c.plasma,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (restSecondsRemaining > 0) {
                        Text(
                            text = "REST ${restSecondsRemaining}s",
                            color = c.proteinInk,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StepperControl(
                        label = "Load",
                        value = formatWeight(workingWeightKg, state.usePounds),
                        onMinus = { workingWeightKg = (workingWeightKg - 2.5).coerceAtLeast(0.0) },
                        onPlus = { workingWeightKg = (workingWeightKg + 2.5).coerceAtMost(400.0) },
                        modifier = Modifier.weight(1f),
                    )
                    StepperControl(
                        label = "Reps",
                        value = "$reps reps",
                        onMinus = { reps = (reps - 1).coerceAtLeast(1) },
                        onPlus = { reps = (reps + 1).coerceAtMost(50) },
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Est. 1RM: ${formatWeight(oneRm.estimated1RmKg, state.usePounds)}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.inkPrimary,
                    )
                    Text(
                        text = plates.formatPerSide(),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = c.proteinInk,
                    )
                }

                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { showWarmups = !showWarmups },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (showWarmups) "Hide Warm-Up Ramp (${warmups.size} sets)" else "Show Warm-Up Set Ramp (${warmups.size} sets)",
                        color = c.hydrationInk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
                if (showWarmups) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        warmups.forEach { w ->
                            Text(
                                text = "W${w.setNumber}: ${formatWeight(w.weightKg, state.usePounds)} × ${w.reps} (${w.percentOfWorking}%) — ${w.note}",
                                fontSize = 12.sp,
                                color = c.inkSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            store.logWorkoutSet(
                                exerciseId = selectedExercise.id,
                                exerciseName = selectedExercise.name,
                                weightKg = workingWeightKg,
                                reps = reps,
                            )
                            restSecondsRemaining = 90
                            bridge.scheduleRestTimerAlert(90, selectedExercise.name)
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                    ) {
                        Text("Log Set + 90s Rest", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    if (restSecondsRemaining > 0) {
                        OutlinedButton(
                            onClick = {
                                val next = (restSecondsRemaining + 30).coerceAtMost(600)
                                restSecondsRemaining = next
                                bridge.scheduleRestTimerAlert(next, selectedExercise.name)
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) {
                            Text("+30s", color = c.proteinInk, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                restSecondsRemaining = 0
                                bridge.cancelRestTimerAlert()
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) {
                            Text("Skip", color = c.inkPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Logged Sets Today
        if (state.workoutSets.isNotEmpty()) {
            item {
                Text(
                    text = "Logged Sets (${state.workoutSets.size} · ${formatWeight(state.totalVolumeKg, state.usePounds)} vol)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = c.inkPrimary,
                )
            }
            items(state.workoutSets.take(8), key = { it.id }) { set ->
                RynpaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(set.exerciseName, fontWeight = FontWeight.Bold, color = c.inkPrimary, fontSize = 14.sp)
                            Text(
                                text = "${formatWeight(set.weightKg, state.usePounds)} × ${set.reps} · 1RM ${formatWeight(set.estimated1RmKg, state.usePounds)}",
                                fontSize = 12.sp,
                                color = c.inkSecondary,
                            )
                        }
                        TextButton(
                            onClick = { store.deleteWorkoutSet(set.id) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Remove", fontSize = 12.sp, color = c.inkSecondary)
                        }
                    }
                }
            }
        }

        // Cardio & HIIT Conditioning Logger
        item {
            RynpaceCard {
                Text("Cardio & HIIT Conditioning", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("Run", "Cycle", "Row", "HIIT", "Walk")) { mode ->
                        FilterChip(
                            selected = cardioModality == mode,
                            onClick = {
                                cardioModality = mode
                                if (mode == "HIIT" && cardioIntervals == 0) cardioIntervals = 8
                            },
                            label = { Text(mode) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StepperControl(
                        label = "Minutes",
                        value = "${cardioMinutes}m",
                        onMinus = { cardioMinutes = (cardioMinutes - 5).coerceAtLeast(5) },
                        onPlus = { cardioMinutes = (cardioMinutes + 5).coerceAtMost(240) },
                        modifier = Modifier.weight(1f),
                    )
                    if (cardioModality == "HIIT") {
                        StepperControl(
                            label = "Intervals",
                            value = "${cardioIntervals}x",
                            onMinus = { cardioIntervals = (cardioIntervals - 1).coerceAtLeast(1) },
                            onPlus = { cardioIntervals = (cardioIntervals + 1).coerceAtMost(40) },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        StepperControl(
                            label = "Distance",
                            value = "${formatOneDecimal(cardioDistanceKm)} km",
                            onMinus = { cardioDistanceKm = (cardioDistanceKm - 0.5).coerceAtLeast(0.0) },
                            onPlus = { cardioDistanceKm = (cardioDistanceKm + 0.5).coerceAtMost(100.0) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                val pacePreview = if (cardioModality != "HIIT" && cardioDistanceKm > 0.2) {
                    val p = ProgressionEngine.calculateRunningPace(cardioDistanceKm, cardioMinutes * 60)
                    "Pace ${p.paceMinPerKm}/km"
                } else if (cardioModality == "HIIT") {
                    "$cardioIntervals rounds · high-output conditioning"
                } else {
                    "Steady cardio session"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(pacePreview, fontSize = 12.sp, color = c.hydrationInk, fontWeight = FontWeight.SemiBold)
                    Button(
                        onClick = {
                            store.logCardio(
                                modality = cardioModality,
                                durationMinutes = cardioMinutes,
                                distanceKm = if (cardioModality == "HIIT") 0.0 else cardioDistanceKm,
                                intervals = if (cardioModality == "HIIT") cardioIntervals else 0,
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.plasmaDeep),
                    ) {
                        Text("Log $cardioModality", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
                if (state.cardioLogs.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    state.cardioLogs.take(3).forEach { log ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val dist = if (log.distanceKm > 0.0) " · ${formatOneDecimal(log.distanceKm)} km" else ""
                            val iv = if (log.intervals > 0) " · ${log.intervals} rounds" else ""
                            Text(
                                text = "${log.modality} · ${log.durationMinutes}m$dist$iv (~${log.caloriesKcal} kcal)",
                                fontSize = 12.sp,
                                color = c.inkPrimary,
                            )
                            TextButton(onClick = { store.deleteCardio(log.id) }) {
                                Text("Remove", fontSize = 11.sp, color = c.inkSecondary)
                            }
                        }
                    }
                }
            }
        }

        // Complete 682-Exercise Offline Catalog Picker
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Exercise Library (${filteredCatalog.size} / ${SharedExerciseCatalog.ALL_EXERCISES.size} Offline)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.inkPrimary,
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Search 682 exercises by name, muscle, or equipment") },
                    singleLine = true,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("All", "Push", "Pull", "Legs", "Core", "Chest", "Back", "Shoulders", "Arms", "Glutes")) { split ->
                        FilterChip(
                            selected = selectedSplit == split,
                            onClick = { selectedSplit = split },
                            label = { Text(split) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = c.plasma.copy(alpha = 0.2f),
                                selectedLabelColor = c.inkPrimary,
                            ),
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SharedExerciseCatalog.EQUIPMENT_FILTERS) { eq ->
                        FilterChip(
                            selected = selectedEquipment == eq,
                            onClick = { selectedEquipment = eq },
                            label = { Text(eq, fontSize = 11.sp) },
                        )
                    }
                }
            }
        }

        items(filteredCatalog.take(60), key = { it.id }) { ex ->
            val isSelected = ex.id == selectedExerciseId
            RynpaceCard(
                modifier = Modifier.clickable { selectedExerciseId = ex.id },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ex.name,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) c.plasma else c.inkPrimary,
                            fontSize = 15.sp,
                        )
                        Text(
                            text = "${ex.muscleGroup} · ${ex.equipment} · ${ex.difficulty} · ${ex.primaryMuscles.joinToString()}",
                            fontSize = 12.sp,
                            color = c.inkSecondary,
                        )
                    }
                    Text(
                        text = if (isSelected) "Active" else "Select",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) c.proteinInk else c.inkSecondary,
                    )
                }
            }
        }
    }
}

@Composable
fun StatsTab(
    state: RynpaceDiaryState,
    store: RynpaceDiaryStore,
) {
    val c = LocalRynpaceColors.current
    var weightInputKg by rememberSaveable { mutableDoubleStateOf(state.latestWeightKg ?: 76.0) }
    var targetFeedback by remember { mutableStateOf<String?>(null) }
    val adaptive = state.adaptiveTdee
    val dots = remember(weightInputKg, state.bestSet1RmKg) {
        val total = (state.bestSet1RmKg * 3.0).coerceAtLeast(300.0)
        ProgressionEngine.calculatePowerliftingScores(totalKg = total, bodyWeightKg = weightInputKg, isFemale = false)
    }
    val topLifts = remember(state.best1RmByExercise) {
        state.best1RmByExercise.entries.sortedByDescending { it.value }.take(5)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(c.canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("ADAPTIVE TDEE, TRENDS & STRENGTH", color = c.plasma, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("Stats", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = c.inkPrimary)
            }
        }

        // Adaptive TDEE Coaching Card (100% Offline)
        item {
            RynpaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Adaptive Expenditure (TDEE)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.inkPrimary)
                    Text(adaptive.confidence.label, fontSize = 11.sp, color = c.proteinInk, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GoalMode.entries) { mode ->
                        FilterChip(
                            selected = state.goalMode == mode,
                            onClick = { store.setGoalMode(mode) },
                            label = { Text(mode.label, fontSize = 12.sp) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatColumn("Est. TDEE", "${adaptive.estimatedTdeeKcal}", c.plasma)
                    StatColumn("Target", "${adaptive.recommendedCalories}", c.proteinInk)
                    StatColumn("Protein", "${adaptive.recommendedProteinG}g", c.hydrationInk)
                    StatColumn("Carbs / Fat", "${adaptive.recommendedCarbsG}/${adaptive.recommendedFatG}", c.carbsInk)
                }
                Spacer(Modifier.height(8.dp))
                Text(adaptive.summary, fontSize = 12.sp, color = c.inkSecondary)
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        store.applyAdaptiveTargets()
                        targetFeedback = "Applied ${adaptive.recommendedCalories} kcal · ${adaptive.recommendedProteinG}g P targets."
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                ) {
                    Text("Apply Recommended Calorie & Macro Targets", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                targetFeedback?.let { msg ->
                    Spacer(Modifier.height(6.dp))
                    Text(msg, fontSize = 12.sp, color = c.proteinInk, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Body Weight Tracker + Live Trend Line Chart
        item {
            RynpaceCard {
                Text("Scale vs. Trend Weight", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.latestWeightKg?.let {
                        "Latest: ${formatWeight(it, state.usePounds)} · Trend: ${formatWeight(adaptive.trendEndKg, state.usePounds)}"
                    } ?: "Log daily weigh-ins to plot your smoothed trend line",
                    fontSize = 12.sp,
                    color = c.inkSecondary,
                )
                if (adaptive.trendSeries.size >= 2) {
                    Spacer(Modifier.height(12.dp))
                    WeightTrendCanvasChart(
                        points = adaptive.trendSeries,
                        scaleColor = c.inkSecondary,
                        trendColor = c.plasma,
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StepperControl(
                        label = "Weigh-In",
                        value = formatWeight(weightInputKg, state.usePounds),
                        onMinus = { weightInputKg = (weightInputKg - 0.5).coerceAtLeast(35.0) },
                        onPlus = { weightInputKg = (weightInputKg + 0.5).coerceAtMost(220.0) },
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { store.logBodyWeight(weightInputKg, label = "#${state.weightHistory.size + 1}") },
                        modifier = Modifier.heightIn(min = 52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Per-Exercise Best Est. 1RM
        if (topLifts.isNotEmpty()) {
            item {
                RynpaceCard {
                    Text("Per-Exercise Estimated 1RM Leaders", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.inkPrimary)
                    Spacer(Modifier.height(8.dp))
                    topLifts.forEach { (name, est1Rm) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(name, fontSize = 13.sp, color = c.inkPrimary, fontWeight = FontWeight.Medium)
                            Text(formatWeight(est1Rm, state.usePounds), fontSize = 13.sp, color = c.proteinInk, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item {
            RynpaceCard {
                Text("Strength Classification (DOTS / Wilks)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatColumn("DOTS", formatOneDecimal(dots.dots), c.plasma)
                    StatColumn("Wilks", formatOneDecimal(dots.wilks), c.proteinInk)
                    StatColumn("Class", dots.classification, c.carbsInk)
                }
            }
        }
    }
}

@Composable
private fun WeightTrendCanvasChart(
    points: List<SharedTrendPoint>,
    scaleColor: Color,
    trendColor: Color,
    modifier: Modifier = Modifier,
) {
    val allVals = points.flatMap { listOf(it.scaleKg, it.trendKg) }
    val minV = (allVals.minOrNull() ?: 60.0) - 0.5
    val maxV = (allVals.maxOrNull() ?: 80.0) + 0.5
    val span = (maxV - minV).coerceAtLeast(1.0)

    Canvas(modifier = modifier) {
        val padX = 16f
        val padY = 14f
        val chartW = (size.width - padX * 2).coerceAtLeast(1f)
        val chartH = (size.height - padY * 2).coerceAtLeast(1f)
        val stepX = if (points.size > 1) chartW / (points.size - 1) else chartW

        val trendPath = Path()
        points.forEachIndexed { idx, pt ->
            val x = padX + idx * stepX
            val scaleY = padY + chartH - (((pt.scaleKg - minV) / span).toFloat() * chartH)
            val trendY = padY + chartH - (((pt.trendKg - minV) / span).toFloat() * chartH)

            drawCircle(
                color = scaleColor.copy(alpha = 0.65f),
                radius = 5f,
                center = Offset(x, scaleY),
            )
            if (idx == 0) {
                trendPath.moveTo(x, trendY)
            } else {
                trendPath.lineTo(x, trendY)
            }
        }
        drawPath(
            path = trendPath,
            color = trendColor,
            style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun SettingsTab(
    state: RynpaceDiaryState,
    store: RynpaceDiaryStore,
    bridge: RynpacePlatformBridge,
    onLockNow: () -> Unit,
) {
    val c = LocalRynpaceColors.current
    var backupText by remember { mutableStateOf("") }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var csvInput by remember { mutableStateOf("") }
    var csvStatus by remember { mutableStateOf<String?>(null) }
    var bridgeStatus by remember { mutableStateOf<String?>(null) }
    val caps = bridge.capabilities

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(c.canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("LOCAL VAULT, MIGRATION & PREFERENCES", color = c.plasma, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = c.inkPrimary)
            }
        }

        item {
            RynpaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dark Theme (Forged Titanium)", fontWeight = FontWeight.Bold, color = c.inkPrimary)
                        Text("Switch between Dark and Forged Chalk Light", fontSize = 12.sp, color = c.inkSecondary)
                    }
                    Switch(checked = state.darkTheme, onCheckedChange = { store.setDarkTheme(it) })
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use Pounds (lb)", fontWeight = FontWeight.Bold, color = c.inkPrimary)
                        Text("Currently displaying ${state.weightUnit.label}", fontSize = 12.sp, color = c.inkSecondary)
                    }
                    Switch(checked = state.usePounds, onCheckedChange = { store.setUsePounds(it) })
                }
            }
        }

        // Apple Health / Health Sync + Biometric Vault Security Card
        item {
            RynpaceCard {
                Text("Native Device Bridges", fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(4.dp))
                Text(caps.platformLabel, fontSize = 12.sp, color = c.plasma, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Vault Biometric Lock", fontWeight = FontWeight.Bold, color = c.inkPrimary)
                        Text("Protect local records with Face ID / Touch ID / Passcode", fontSize = 12.sp, color = c.inkSecondary)
                    }
                    Switch(
                        checked = state.vaultLockEnabled,
                        onCheckedChange = { desired ->
                            bridge.authenticateVault(
                                if (desired) "Enable Rynpace Vault Lock" else "Disable Rynpace Vault Lock",
                            ) { outcome ->
                                if (outcome.authenticated) {
                                    store.setVaultLockEnabled(desired)
                                    bridge.saveVaultSecret("vault_lock_marker", if (desired) "enabled" else "disabled")
                                    bridgeStatus = "${outcome.biometryLabel}: Vault lock ${if (desired) "enabled" else "disabled"}."
                                } else {
                                    bridgeStatus = outcome.message
                                }
                            }
                        },
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            bridge.requestHealthSync { summary ->
                                store.applyHealthSync(summary)
                                bridgeStatus = summary.statusMessage
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        border = BorderStroke(1.dp, c.border),
                    ) {
                        Text("Sync Health", color = c.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (state.vaultLockEnabled) {
                        OutlinedButton(
                            onClick = onLockNow,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            border = BorderStroke(1.dp, c.plasma.copy(alpha = 0.6f)),
                        ) {
                            Text("Lock Now", color = c.plasma, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                bridgeStatus?.let { msg ->
                    Spacer(Modifier.height(8.dp))
                    Text(msg, fontSize = 12.sp, color = c.proteinInk, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        item {
            RynpaceCard {
                Text("Daily Targets", fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StepperControl(
                        label = "Calories",
                        value = "${state.calorieTarget}",
                        onMinus = { store.updateTargets(calorieTarget = state.calorieTarget - 100) },
                        onPlus = { store.updateTargets(calorieTarget = state.calorieTarget + 100) },
                        modifier = Modifier.weight(1f),
                    )
                    StepperControl(
                        label = "Protein (g)",
                        value = "${state.proteinTargetG}g",
                        onMinus = { store.updateTargets(proteinTargetG = state.proteinTargetG - 5) },
                        onPlus = { store.updateTargets(proteinTargetG = state.proteinTargetG + 5) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // CSV Migration Importer (Strong, Hevy, FitNotes, MyFitnessPal, Cronometer)
        item {
            RynpaceCard {
                Text("Import CSV History", fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Paste CSV from Strong, Hevy, FitNotes, MyFitnessPal, or Cronometer to migrate workouts & meals offline.",
                    fontSize = 12.sp,
                    color = c.inkSecondary,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = csvInput,
                    onValueChange = { csvInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Paste CSV rows including header") },
                    maxLines = 4,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        val res = store.importCsv(csvInput)
                        csvStatus = if (res.errorMessage.isNotEmpty()) {
                            res.errorMessage
                        } else {
                            csvInput = ""
                            "${res.detectedFormat}: imported ${res.workouts.size} sets & ${res.foods.size} food entries."
                        }
                    },
                    enabled = csvInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.plasmaDeep),
                ) {
                    Text("Import CSV", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                csvStatus?.let { msg ->
                    Spacer(Modifier.height(6.dp))
                    Text(msg, fontSize = 12.sp, color = c.proteinInk, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Privacy-First Cross-Device Wi-Fi LAN Sync (Zero Cloud Server)
        item {
            var lanPeerUrl by rememberSaveable { mutableStateOf("") }
            var lanPin by rememberSaveable { mutableStateOf("") }
            var lanBusy by remember { mutableStateOf(false) }
            var lanStatus by remember { mutableStateOf<String?>(null) }
            RynpaceCard {
                Text("Local Wi-Fi Sync (Android ↔ iPhone)", fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Transfer your diary directly over home Wi-Fi using a 6-digit pairing PIN — zero cloud servers, private LAN IPs only.",
                    fontSize = 12.sp,
                    color = c.inkSecondary,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = lanPeerUrl,
                    onValueChange = { lanPeerUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Peer URL (e.g. http://192.168.1.42:8765)") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = lanPin,
                    onValueChange = { lanPin = it.filter { ch -> ch.isDigit() }.take(6) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("6-digit Pairing PIN") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            lanBusy = true
                            lanStatus = "Pulling snapshot over local Wi-Fi..."
                            SharedLanSyncProtocol.pullFromPeer(
                                rawBaseUrl = lanPeerUrl,
                                pin = lanPin,
                                bridge = bridge,
                                store = store,
                            ) { result ->
                                lanBusy = false
                                lanStatus = result.fold(
                                    onSuccess = { it },
                                    onFailure = { it.message ?: "Wi-Fi pull failed." },
                                )
                            }
                        },
                        enabled = !lanBusy && lanPeerUrl.isNotBlank() && lanPin.length == 6,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                    ) {
                        Text("Pull from Peer", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            lanBusy = true
                            lanStatus = "Pushing snapshot over local Wi-Fi..."
                            SharedLanSyncProtocol.pushToPeer(
                                rawBaseUrl = lanPeerUrl,
                                pin = lanPin,
                                deviceName = RynpaceSharedApi.platformSummary(),
                                bridge = bridge,
                                store = store,
                            ) { result ->
                                lanBusy = false
                                lanStatus = result.fold(
                                    onSuccess = { it },
                                    onFailure = { it.message ?: "Wi-Fi push failed." },
                                )
                            }
                        },
                        enabled = !lanBusy && lanPeerUrl.isNotBlank() && lanPin.length == 6,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        border = BorderStroke(1.dp, c.border),
                    ) {
                        Text("Push to Peer", color = c.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
                lanStatus?.let { msg ->
                    Spacer(Modifier.height(8.dp))
                    Text(msg, fontSize = 12.sp, color = c.proteinInk, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Full JSON Backup Export & Restore
        item {
            RynpaceCard {
                Text("Privacy & Local Backup / Restore", fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Zero accounts · Zero telemetry · Persisted locally in sandboxed app storage (${RynpaceSharedApi.platformSummary()}).",
                    fontSize = 12.sp,
                    color = c.inkSecondary,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = backupText,
                    onValueChange = { backupText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("JSON backup snapshot (export or paste to restore)") },
                    maxLines = 4,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            backupText = store.exportJsonBackup()
                            backupStatus = "Exported JSON snapshot (${backupText.length} bytes). Copy to save offline."
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        border = BorderStroke(1.dp, c.border),
                    ) {
                        Text("Export JSON", color = c.inkPrimary, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            store.importJsonBackup(backupText)
                                .onSuccess { backupStatus = it }
                                .onFailure { backupStatus = it.message ?: "Invalid backup JSON." }
                        },
                        enabled = backupText.isNotBlank(),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                    ) {
                        Text("Restore", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            store.clearTodayLogs()
                            backupStatus = "Cleared today's logs"
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                        border = BorderStroke(1.dp, c.border),
                    ) {
                        Text("Clear", color = c.plasma, fontSize = 12.sp)
                    }
                }
                backupStatus?.let { msg ->
                    Spacer(Modifier.height(8.dp))
                    Text(msg, fontSize = 12.sp, color = c.proteinInk, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun StepperControl(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalRynpaceColors.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c.inkSecondary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                onClick = onMinus,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                border = BorderStroke(1.dp, c.border),
            ) {
                Text("-", fontWeight = FontWeight.Bold, color = c.inkPrimary)
            }
            Text(
                text = value,
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = c.inkPrimary,
                maxLines = 1,
            )
            OutlinedButton(
                onClick = onPlus,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                border = BorderStroke(1.dp, c.border),
            ) {
                Text("+", fontWeight = FontWeight.Bold, color = c.inkPrimary)
            }
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String, color: Color) {
    val c = LocalRynpaceColors.current
    Column {
        Text(label, fontSize = 11.sp, color = c.inkSecondary, fontWeight = FontWeight.SemiBold)
        Text(value, fontSize = 17.sp, color = color, fontWeight = FontWeight.ExtraBold)
    }
}
