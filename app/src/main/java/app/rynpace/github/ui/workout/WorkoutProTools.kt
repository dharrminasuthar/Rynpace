package app.rynpace.github.ui.workout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.data.workout.MuscleAnalyticsMode
import app.rynpace.github.data.workout.MuscleRecoveryEngine
import app.rynpace.github.data.workout.ProgressionEngine
import app.rynpace.github.data.workout.ProgressionRule
import app.rynpace.github.ui.components.tabularNums
import app.rynpace.github.ui.components.tactilePress
import kotlinx.coroutines.delay

/**
 * Full-screen Pro Strength Hub combining OpenGym-inspired depth into Rynpace:
 * 1) 3-Mode Muscle Analytics (Sets MEV/MRV, Recovery % + ETA, Strength Decay)
 * 2) Auditable 9-Rule Progression & 8-Formula Ensemble 1RM + Plate Math
 * 3) Pro Calculators (DOTS/Wilks/IPF GL, FFMI/Navy BF%, Structural Balance, Running Pace)
 * 4) Full-screen Circuit / AMRAP / EMOM / Tabata Player
 */
@Composable
fun ProStrengthToolsDialog(
    sessions: List<WorkoutSessionWithSets>,
    prefs: UserPreferences,
    initialTab: Int = 0,
    onDismiss: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    val tabs = listOf("Recovery", "Rules & 1RM", "Calculators")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("pro_strength_tools_dialog"),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pro Strength Lab",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Auditable progression, muscle recovery & strength calculators",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("pro_tools_close")) {
                        Icon(Icons.Default.Close, contentDescription = "Close Pro Strength Lab")
                    }
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tabs.indices.toList()) { idx ->
                        FilterChip(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            label = { Text(tabs[idx]) },
                            modifier = Modifier.testTag("pro_tools_tab_$idx")
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTab) {
                        0 -> MuscleRecoveryAnalyticsPane(sessions = sessions)
                        1 -> ProgressionAndEnsemble1RmPane(prefs = prefs)
                        else -> ProStrengthCalculatorsPane(prefs = prefs)
                    }
                }
            }
        }
    }
}

@Composable
fun MuscleRecoveryAnalyticsPane(
    sessions: List<WorkoutSessionWithSets>,
    modifier: Modifier = Modifier
) {
    var mode by rememberSaveable { mutableStateOf(MuscleAnalyticsMode.FATIGUE_RECOVERY) }
    val analytics = remember(sessions) { MuscleRecoveryEngine.analyze(sessions) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MuscleAnalyticsMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = { mode = m },
                        label = { Text(m.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            val subtitle = when (mode) {
                MuscleAnalyticsMode.VOLUME_SETS ->
                    "Weekly working sets compared against Minimum Effective Volume (MEV) and Maximum Recoverable Volume (MRV)."
                MuscleAnalyticsMode.FATIGUE_RECOVERY ->
                    "Exponential fatigue decay using muscle-size half-lives (24h small, 30h medium, 48h large compounds)."
                MuscleAnalyticsMode.RETAINED_STRENGTH ->
                    "Estimates retained strength after 14+ days untrained so you know where to resume safely."
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(analytics, key = { it.muscle }) { item ->
            val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
            val accent = when (mode) {
                MuscleAnalyticsMode.VOLUME_SETS -> when (item.volumeZone) {
                    "Optimal (MEV-MRV)" -> inks.proteinInk
                    "Above MRV" -> inks.fatInk
                    "Below MEV" -> inks.carbsInk
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                MuscleAnalyticsMode.FATIGUE_RECOVERY -> when {
                    item.recoveryPercent >= 88 -> inks.proteinInk
                    item.recoveryPercent >= 65 -> inks.carbsInk
                    else -> inks.fatInk
                }
                MuscleAnalyticsMode.RETAINED_STRENGTH -> when {
                    item.retainedStrengthPercent >= 95 -> inks.proteinInk
                    item.retainedStrengthPercent >= 85 -> inks.carbsInk
                    else -> inks.fatInk
                }
            }

            val progress = when (mode) {
                MuscleAnalyticsMode.VOLUME_SETS -> (item.weeklyHardSets.toFloat() / item.mrvSets.coerceAtLeast(1)).coerceIn(0f, 1f)
                MuscleAnalyticsMode.FATIGUE_RECOVERY -> (item.recoveryPercent / 100f).coerceIn(0f, 1f)
                MuscleAnalyticsMode.RETAINED_STRENGTH -> (item.retainedStrengthPercent / 100f).coerceIn(0f, 1f)
            }

            val headlineMetric = when (mode) {
                MuscleAnalyticsMode.VOLUME_SETS -> "${item.weeklyHardSets} / ${item.mevSets}-${item.mrvSets} sets"
                MuscleAnalyticsMode.FATIGUE_RECOVERY ->
                    if (item.hoursToFullRecovery == 0) "${item.recoveryPercent}% · Fresh"
                    else "${item.recoveryPercent}% · ~${item.hoursToFullRecovery}h to fresh"
                MuscleAnalyticsMode.RETAINED_STRENGTH ->
                    if (item.daysSinceTrained == null) "No logs yet"
                    else "${item.retainedStrengthPercent}% · ${item.daysSinceTrained}d ago"
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.muscle,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = accent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = headlineMetric,
                                style = MaterialTheme.typography.labelMedium.tabularNums().copy(fontWeight = FontWeight.SemiBold),
                                color = accent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = accent,
                        trackColor = accent.copy(alpha = 0.14f)
                    )
                    Text(
                        text = item.plainEnglishAdvice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgressionAndEnsemble1RmPane(prefs: UserPreferences) {
    var selectedRule by rememberSaveable { mutableStateOf(ProgressionRule.DOUBLE_PROGRESSION) }
    var weightText by rememberSaveable { mutableStateOf(if (prefs.weightUnit == WeightUnit.LB) "185" else "80") }
    var repsText by rememberSaveable { mutableStateOf("8") }
    var setsText by rememberSaveable { mutableStateOf("3") }
    var waveWeek by rememberSaveable { mutableIntStateOf(0) }
    var hitTarget by rememberSaveable { mutableStateOf(true) }

    val unitLabel = if (prefs.weightUnit == WeightUnit.LB) "lb" else "kg"
    val rawW = weightText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val weightKg = UnitFormatters.displayToKg(rawW, prefs.weightUnit)
    val reps = repsText.toIntOrNull()?.coerceIn(1, 30) ?: 8
    val sets = setsText.toIntOrNull()?.coerceIn(1, 10) ?: 3

    val ensemble = remember(weightKg, reps) { ProgressionEngine.estimateEnsemble1Rm(weightKg, reps) }
    val recommendation = remember(selectedRule, weightKg, reps, sets, hitTarget, waveWeek, prefs.weightUnit) {
        ProgressionEngine.recommendNext(
            rule = selectedRule,
            lastWeightKg = weightKg,
            lastReps = reps,
            lastSets = sets,
            allSetsHitTarget = hitTarget,
            waveWeekIndex = waveWeek,
            unit = prefs.weightUnit,
            historicalBest1RmKg = ensemble.estimated1RmKg
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Auditable Progression Rule",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ProgressionRule.entries) { rule ->
                    FilterChip(
                        selected = selectedRule == rule,
                        onClick = { selectedRule = rule },
                        label = { Text(rule.displayName) }
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = selectedRule.shortSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = weightText,
                    onValueChange = { weightText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(6) },
                    label = { Text("Weight ($unitLabel)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1.2f)
                )
                OutlinedTextField(
                    value = repsText,
                    onValueChange = { repsText = it.filter { ch -> ch.isDigit() }.take(2) },
                    label = { Text("Reps") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.9f)
                )
                OutlinedTextField(
                    value = setsText,
                    onValueChange = { setsText = it.filter { ch -> ch.isDigit() }.take(2) },
                    label = { Text("Sets") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.9f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = hitTarget,
                    onClick = { hitTarget = true },
                    label = { Text("All sets hit target") }
                )
                FilterChip(
                    selected = !hitTarget,
                    onClick = { hitTarget = false },
                    label = { Text("Missed reps") }
                )
                if (selectedRule == ProgressionRule.WENDLER_531 || selectedRule == ProgressionRule.DUP_WAVE) {
                    FilterChip(
                        selected = true,
                        onClick = { waveWeek = (waveWeek + 1) % 4 },
                        label = { Text("Week ${(waveWeek % 4) + 1}") }
                    )
                }
            }
        }

        item {
            val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
            val nextDisplay = UnitFormatters.formatWeight(recommendation.nextWeightKg, prefs.weightUnit)
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, inks.proteinInk.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Next Session Prescription",
                        style = MaterialTheme.typography.labelMedium,
                        color = inks.proteinInk
                    )
                    Text(
                        text = "${recommendation.nextSets} x ${recommendation.nextReps} @ $nextDisplay",
                        style = MaterialTheme.typography.headlineSmall.tabularNums().copy(fontWeight = FontWeight.Black)
                    )
                    Text(
                        text = recommendation.plainEnglishReason,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = "Barbell load: ${recommendation.plateBreakdown.formatPerSide()}",
                            style = MaterialTheme.typography.labelMedium.tabularNums(),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    recommendation.prProximity?.let { pr ->
                        Text(
                            text = "${pr.headline} — ${pr.detail}",
                            style = MaterialTheme.typography.labelMedium,
                            color = inks.carbsInk
                        )
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "8-Formula Ensemble 1RM",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = UnitFormatters.formatWeight(ensemble.estimated1RmKg, prefs.weightUnit),
                        style = MaterialTheme.typography.headlineMedium.tabularNums().copy(fontWeight = FontWeight.Black),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = ensemble.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text(
                        text = "%1RM Rep-Max Table",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ensemble.repMaxTableKg) { (repCount, kg) ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("${repCount}RM", style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        text = UnitFormatters.formatWeight(kg, prefs.weightUnit),
                                        style = MaterialTheme.typography.labelMedium.tabularNums().copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProStrengthCalculatorsPane(prefs: UserPreferences) {
    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    val isLb = prefs.weightUnit == WeightUnit.LB
    val isMi = prefs.distanceUnit == app.rynpace.github.data.preferences.DistanceUnit.MI
    val wLabel = if (isLb) "lb" else "kg"
    val lenLabel = if (isLb) "in" else "cm"
    val distLabel = if (isMi) "mi" else "km"
    fun kgToDisplay(kg: Double): String = if (isLb) (kg * 2.20462262).toInt().toString() else kg.toInt().toString()
    fun displayToKg(v: Double): Double = if (isLb) v / 2.20462262 else v
    fun displayLenToCm(v: Double?): Double? = v?.let { if (isLb) it * 2.54 else it }

    var totalText by rememberSaveable(isLb) { mutableStateOf(kgToDisplay(420.0)) }
    var bwText by rememberSaveable(isLb, prefs.biometricWeightKg) { mutableStateOf(kgToDisplay(prefs.biometricWeightKg)) }
    var isFemale by rememberSaveable { mutableStateOf(prefs.biometricSex.equals("FEMALE", ignoreCase = true)) }
    var waistText by rememberSaveable(isLb) { mutableStateOf(if (isLb) "32" else "82") }
    var neckText by rememberSaveable(isLb) { mutableStateOf(if (isLb) "15" else "38") }
    var hipText by rememberSaveable(isLb) { mutableStateOf(if (isLb) "38" else "96") }
    var squatText by rememberSaveable(isLb) { mutableStateOf(kgToDisplay(140.0)) }
    var benchText by rememberSaveable(isLb) { mutableStateOf(kgToDisplay(100.0)) }
    var deadliftText by rememberSaveable(isLb) { mutableStateOf(kgToDisplay(180.0)) }
    var ohpText by rememberSaveable(isLb) { mutableStateOf(kgToDisplay(65.0)) }
    var rowText by rememberSaveable(isLb) { mutableStateOf(kgToDisplay(95.0)) }
    var runDistText by rememberSaveable(isMi) { mutableStateOf(if (isMi) "3.1" else "5.0") }
    var runMinText by rememberSaveable { mutableStateOf("24") }

    val bwKg = displayToKg(bwText.toDoubleOrNull() ?: if (isLb) 165.0 else 75.0).coerceIn(40.0, 210.0)
    val totalKg = displayToKg(totalText.toDoubleOrNull() ?: if (isLb) 925.0 else 420.0).coerceAtLeast(0.0)
    val pl = remember(totalKg, bwKg, isFemale) {
        ProgressionEngine.calculatePowerliftingScores(totalKg, bwKg, isFemale)
    }
    val bodyComp = remember(bwKg, prefs.biometricHeightCm, isFemale, neckText, waistText, hipText, isLb) {
        ProgressionEngine.calculateBodyComp(
            weightKg = bwKg,
            heightCm = prefs.biometricHeightCm,
            isFemale = isFemale,
            neckCm = displayLenToCm(neckText.toDoubleOrNull()),
            waistCm = displayLenToCm(waistText.toDoubleOrNull()),
            hipCm = if (isFemale) displayLenToCm(hipText.toDoubleOrNull()) else null
        )
    }
    val balance = remember(squatText, benchText, deadliftText, ohpText, rowText, isLb) {
        ProgressionEngine.evaluateStructuralBalance(
            squat1RmKg = displayToKg(squatText.toDoubleOrNull() ?: if (isLb) 315.0 else 140.0),
            bench1RmKg = displayToKg(benchText.toDoubleOrNull() ?: if (isLb) 225.0 else 100.0),
            deadlift1RmKg = displayToKg(deadliftText.toDoubleOrNull() ?: if (isLb) 405.0 else 180.0),
            ohp1RmKg = displayToKg(ohpText.toDoubleOrNull() ?: if (isLb) 145.0 else 65.0),
            row1RmKg = displayToKg(rowText.toDoubleOrNull() ?: if (isLb) 205.0 else 95.0)
        )
    }
    val running = remember(runDistText, runMinText, isMi) {
        val rawDist = runDistText.toDoubleOrNull() ?: if (isMi) 3.1 else 5.0
        val distKm = if (isMi) rawDist * 1.609344 else rawDist
        ProgressionEngine.calculateRunningPace(
            distanceKm = distKm,
            durationSeconds = ((runMinText.toDoubleOrNull() ?: 24.0) * 60.0).toInt()
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("DOTS / Wilks / IPF GL", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = totalText,
                            onValueChange = { totalText = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                            label = { Text("SBD Total ($wLabel)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = bwText,
                            onValueChange = { bwText = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                            label = { Text("Bodyweight ($wLabel)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !isFemale, onClick = { isFemale = false }, label = { Text("Male") })
                        FilterChip(selected = isFemale, onClick = { isFemale = true }, label = { Text("Female") })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricTile("DOTS", pl.dots.toString(), inks.proteinInk)
                        MetricTile("Wilks", pl.wilks.toString(), inks.hydrationInk)
                        MetricTile("IPF GL", pl.ipfGl.toString(), inks.carbsInk)
                        MetricTile("Class", pl.classification, MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("FFMI & U.S. Navy Body Fat %", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = waistText,
                            onValueChange = { waistText = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                            label = { Text("Waist ($lenLabel)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = neckText,
                            onValueChange = { neckText = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                            label = { Text("Neck ($lenLabel)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        if (isFemale) {
                            OutlinedTextField(
                                value = hipText,
                                onValueChange = { hipText = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                                label = { Text("Hip ($lenLabel)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricTile("Norm FFMI", bodyComp.normalizedFfmi.toString(), inks.proteinInk)
                        MetricTile("Navy BF%", bodyComp.navyBodyFatPct?.let { "$it%" } ?: "—", inks.carbsInk)
                        MetricTile("BMI", bodyComp.bmi.toString(), inks.hydrationInk)
                    }
                    Text(
                        text = bodyComp.interpretation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Structural Balance (vs Squat 1RM · $wLabel)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(squatText, { squatText = it.filter(Char::isDigit).take(4) }, label = { Text("Squat") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(benchText, { benchText = it.filter(Char::isDigit).take(4) }, label = { Text("Bench") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(deadliftText, { deadliftText = it.filter(Char::isDigit).take(4) }, label = { Text("Deadlift") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(ohpText, { ohpText = it.filter(Char::isDigit).take(4) }, label = { Text("Overhead Press") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(rowText, { rowText = it.filter(Char::isDigit).take(4) }, label = { Text("Barbell Row") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    balance.forEach { check ->
                        val color = when {
                            check.status.startsWith("Lagging") -> inks.fatInk
                            check.status == "Balanced" -> inks.proteinInk
                            else -> inks.carbsInk
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(check.liftName, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "${check.actualRatioPct}% (target ${check.targetRatioPct}%) · ${check.status}",
                                style = MaterialTheme.typography.labelSmall.tabularNums().copy(fontWeight = FontWeight.SemiBold),
                                color = color
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Running Pace & Race Predictor", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = runDistText,
                            onValueChange = { runDistText = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                            label = { Text("Distance ($distLabel)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = runMinText,
                            onValueChange = { runMinText = it.filter { c -> c.isDigit() || c == '.' }.take(5) },
                            label = { Text("Time (min)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = if (isMi) {
                            "${running.paceMinPerMile} /mi · ${running.paceMinPerKm} /km · ${"%.1f".format(running.speedKmh / 1.609344)} mph"
                        } else {
                            "${running.paceMinPerKm} /km · ${running.paceMinPerMile} /mi · ${running.speedKmh} km/h"
                        },
                        style = MaterialTheme.typography.titleSmall.tabularNums().copy(fontWeight = FontWeight.Bold),
                        color = inks.hydrationInk
                    )
                    Text(
                        text = "Riegel predictions: 5K ${running.predicted5k} · 10K ${running.predicted10k} · HM ${running.predictedHalf} · Marathon ${running.predictedMarathon}",
                        style = MaterialTheme.typography.bodySmall.tabularNums(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.tabularNums().copy(fontWeight = FontWeight.Bold),
            color = color
        )
    }
}

/**
 * Distraction-free Focus View overlay for Active Workouts:
 * Shows 1 uncompleted set at a time with giant tabular numbers, inline barbell plates per side,
 * PR proximity hint, and 1-tap Complete Set.
 */
@Composable
fun ActiveWorkoutFocusOverlay(
    state: ActiveWorkoutState,
    prefs: UserPreferences,
    onToggleComplete: (Long, Long) -> Unit,
    onExitFocus: () -> Unit
) {
    val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
    val nextPair = remember(state.exercises) {
        state.exercises.firstNotNullOfOrNull { ex ->
            val setIdx = ex.sets.indexOfFirst { !it.completed }
            if (setIdx >= 0) Triple(ex, ex.sets[setIdx], setIdx + 1) else null
        }
    }

    Dialog(
        onDismissRequest = onExitFocus,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("active_workout_focus_overlay"),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "FOCUS VIEW",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = inks.carbsInk
                        )
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    OutlinedButton(onClick = onExitFocus) {
                        Text("Exit Focus")
                    }
                }

                if (nextPair == null) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(inks.proteinInk.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Check, null, tint = inks.proteinInk, modifier = Modifier.size(38.dp))
                        }
                        Text(
                            text = "Every planned set is complete!",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Button(onClick = onExitFocus) {
                            Text("Return to Finish Workout")
                        }
                    }
                } else {
                    val (exercise, set, setNumber) = nextPair
                    val unitLabel = if (prefs.weightUnit == WeightUnit.LB) "lb" else "kg"
                    val weightKg = set.canonicalWeightKg
                        ?: WorkoutDraftMath.parseLenientWeightToKg(set.weightKg, prefs.weightUnit)
                        ?: 0.0
                    val reps = set.reps.toIntOrNull() ?: 0
                    val plates = ProgressionEngine.calculatePlates(weightKg, prefs.weightUnit, prefs.defaultBarWeightKg)
                    val est1Rm = ProgressionEngine.estimateEnsemble1Rm(weightKg, reps.coerceAtLeast(1))

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Set $setNumber of ${exercise.sets.size} · ${set.setType}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = exercise.name,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "${set.weightKg} $unitLabel  ×  ${set.reps} reps",
                                style = MaterialTheme.typography.displaySmall.tabularNums().copy(fontWeight = FontWeight.Black),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (weightKg > 0.0) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                ) {
                                    Text(
                                        text = "Plates: ${plates.formatPerSide()} · e1RM ${UnitFormatters.formatWeight(est1Rm.estimated1RmKg, prefs.weightUnit)}",
                                        style = MaterialTheme.typography.labelMedium.tabularNums(),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            exercise.overloadHint?.let { hint ->
                                Text(
                                    text = hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = inks.proteinInk
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { onToggleComplete(exercise.localId, set.localId) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .tactilePress(0.96f)
                            .testTag("focus_complete_set_btn")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Complete Set $setNumber", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Default.SkipNext, contentDescription = null)
                    }
                }

                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetTypePickerSheet(
    currentType: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val options = listOf(
        Triple("NORMAL", "Normal Working Set", "Standard tracked working set counted toward volume & PRs."),
        Triple("WARMUP", "Warm-up (W)", "Ramp-up set excluded from hard volume and fatigue."),
        Triple("DROP", "Drop Set (D)", "Immediately lower load after reaching fatigue."),
        Triple("FAILURE", "To Failure (F)", "Max-effort set taken to technical muscular failure."),
        Triple("REST_PAUSE", "Rest-Pause (RP)", "Brief 15-20s intra-set pause to squeeze extra reps."),
        Triple("UNILATERAL", "Unilateral (L/R)", "Single-arm or single-leg set logged per side.")
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Set Type",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            options.forEach { (code, title, subtitle) ->
                val selected = currentType.equals(code, ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelect(code)
                            onDismiss()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Cancel")
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
