package app.rynpace.github.sharedui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.data.workout.ProgressionEngine
import app.rynpace.github.shared.RynpaceSharedApi
import app.rynpace.github.shared.platform.RynpacePlatformBridge
import app.rynpace.github.shared.store.RynpaceDiaryState
import app.rynpace.github.shared.store.RynpaceDiaryStore
import app.rynpace.github.shared.store.SharedExerciseCatalog
import app.rynpace.github.sharedui.components.Interactive3DAnatomyCard
import app.rynpace.github.sharedui.theme.LocalRynpaceColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun TrainTab(
    state: RynpaceDiaryState,
    store: RynpaceDiaryStore,
) {
    val c = LocalRynpaceColors.current
    var selectedExerciseId by rememberSaveable { mutableStateOf(SharedExerciseCatalog.CORE_STAPLES.first().id) }
    var workingWeightKg by rememberSaveable { mutableDoubleStateOf(80.0) }
    var reps by rememberSaveable { mutableIntStateOf(8) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedSplit by rememberSaveable { mutableStateOf("All") }
    var restSecondsRemaining by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(restSecondsRemaining) {
        if (restSecondsRemaining > 0) {
            delay(1000L)
            restSecondsRemaining -= 1
        }
    }

    val selectedExercise = remember(selectedExerciseId) {
        SharedExerciseCatalog.CORE_STAPLES.firstOrNull { it.id == selectedExerciseId }
            ?: SharedExerciseCatalog.CORE_STAPLES.first()
    }
    val oneRm = remember(workingWeightKg, reps) {
        ProgressionEngine.estimateEnsemble1Rm(workingWeightKg, reps)
    }
    val plates = remember(workingWeightKg, state.usePounds) {
        ProgressionEngine.calculatePlates(workingWeightKg, state.weightUnit, barWeightKg = 20.0)
    }
    val filteredCatalog = remember(searchQuery, selectedSplit) {
        SharedExerciseCatalog.search(searchQuery, selectedSplit)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(c.canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("STRENGTH & FORM LIBRARY", color = c.plasma, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("Train", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = c.inkPrimary)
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

        // Active Set Logger + Live 1RM + Plate Loader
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
                            text = "${selectedExercise.split} · ${selectedExercise.equipment} · ${selectedExercise.primaryMuscles.joinToString()}",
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

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            store.logWorkoutSet(
                                exerciseId = selectedExercise.id,
                                exerciseName = selectedExercise.name,
                                weightKg = workingWeightKg,
                                reps = reps,
                            )
                            restSecondsRemaining = 90
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                    ) {
                        Text("Log Set + 90s Rest", fontWeight = FontWeight.Bold)
                    }
                    if (restSecondsRemaining > 0) {
                        OutlinedButton(
                            onClick = { restSecondsRemaining = 0 },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Skip", color = c.inkPrimary)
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
            items(state.workoutSets.take(6), key = { it.id }) { set ->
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

        // 49 Core Exercise Catalog Picker
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Core Exercise Library (${filteredCatalog.size} / 49 Offline Staples)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.inkPrimary,
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Search muscle, movement, or equipment") },
                    singleLine = true,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("All", "Push", "Pull", "Legs", "Core")) { split ->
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
            }
        }

        items(filteredCatalog, key = { it.id }) { ex ->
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
                            text = "${ex.split} · ${ex.equipment} · ${ex.primaryMuscles.joinToString()}",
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
    val dots = remember(weightInputKg, state.bestSet1RmKg) {
        val total = (state.bestSet1RmKg * 3.0).coerceAtLeast(300.0)
        ProgressionEngine.calculatePowerliftingScores(totalKg = total, bodyWeightKg = weightInputKg, isFemale = false)
    }
    val pace = remember { ProgressionEngine.calculateRunningPace(distanceKm = 5.0, durationSeconds = 24 * 60 + 30) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(c.canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("ANALYTICS & STRENGTH INDEX", color = c.plasma, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("Stats", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = c.inkPrimary)
            }
        }

        item {
            RynpaceCard {
                Text("Body Weight Tracker", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = state.latestWeightKg?.let { "Latest weigh-in: ${formatWeight(it, state.usePounds)}" }
                        ?: "No weigh-in logged yet",
                    fontSize = 13.sp,
                    color = c.inkSecondary,
                )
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

        item {
            RynpaceCard {
                Text("Strength Classification (Shared ProgressionEngine)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatColumn("DOTS", formatOneDecimal(dots.dots), c.plasma)
                    StatColumn("Wilks", formatOneDecimal(dots.wilks), c.proteinInk)
                    StatColumn("Class", dots.classification, c.carbsInk)
                }
            }
        }

        item {
            RynpaceCard {
                Text("Running Pace Predictor (5K @ 24:30)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatColumn("Pace / km", pace.paceMinPerKm, c.hydrationInk)
                    StatColumn("10K Est.", pace.predicted10k, c.inkPrimary)
                    StatColumn("Half Est.", pace.predictedHalf, c.inkPrimary)
                }
            }
        }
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
    var backupPreview by remember { mutableStateOf<String?>(null) }
    var bridgeStatus by remember { mutableStateOf<String?>(null) }
    val caps = bridge.capabilities

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(c.canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("LOCAL VAULT & PREFERENCES", color = c.plasma, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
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

        item {
            RynpaceCard {
                Text("Privacy & Local Backup", fontWeight = FontWeight.Bold, color = c.inkPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Zero accounts · Zero telemetry · Persisted locally in sandboxed app storage (${RynpaceSharedApi.platformSummary()}).",
                    fontSize = 12.sp,
                    color = c.inkSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            val json = store.exportJsonBackup()
                            backupPreview = "Local JSON snapshot ready (${json.length} bytes)"
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        border = BorderStroke(1.dp, c.border),
                    ) {
                        Text("Inspect Backup", color = c.inkPrimary, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            store.clearTodayLogs()
                            backupPreview = "Cleared today's logs"
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        border = BorderStroke(1.dp, c.border),
                    ) {
                        Text("Clear Today", color = c.plasma, fontSize = 12.sp)
                    }
                }
                backupPreview?.let { msg ->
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
private fun StatColumn(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    val c = LocalRynpaceColors.current
    Column {
        Text(label, fontSize = 11.sp, color = c.inkSecondary, fontWeight = FontWeight.SemiBold)
        Text(value, fontSize = 18.sp, color = color, fontWeight = FontWeight.ExtraBold)
    }
}
