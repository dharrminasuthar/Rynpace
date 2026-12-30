package app.rynpace.github.ui.progress

import app.rynpace.github.data.local.hasEnergy
import app.rynpace.github.data.local.sourceLabel
import app.rynpace.github.ui.confirmRemoval
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.preferences.LengthUnit
import app.rynpace.github.data.preferences.PinHashHelper
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.WeightUnit
import androidx.compose.ui.text.input.PasswordVisualTransformation
import app.rynpace.github.ui.components.CoreMetricScreenHeader
import app.rynpace.github.ui.theme.ProteinEmerald
import kotlinx.coroutines.launch
import java.util.Locale

internal fun showMuscleBenchmarks(prefs: UserPreferences, volumes: List<MuscleWeeklyVolume>): Boolean =
    prefs.hasConfiguredProfile && prefs.primaryGoal == "BUILD_MUSCLE" && volumes.any { it.workingSets7d > 0 }

@Composable
fun ProgressScreen(
    viewModel: ProgressViewModel,
    prefs: UserPreferences,
    modifier: Modifier = Modifier,
    onOpenTrain: () -> Unit = {},
    onOpenDiary: (String) -> Unit = {},
    onSetBodyPreferences: (Boolean, Double?) -> Unit = { _, _ -> },
    onSetGoalWeightKg: (Double?) -> Unit = {},
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    quickEntry: Boolean = false,
    consumeQuickEntry: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var page by rememberSaveable { mutableStateOf(StatsPage.OVERVIEW) }
    val today by viewModel.today.collectAsStateWithLifecycle()
    var length by rememberSaveable { mutableIntStateOf(7) }
    var first by rememberSaveable { mutableStateOf("") }
    var last by rememberSaveable { mutableStateOf("") }
    var custom by remember { mutableStateOf(false) }
    var report by remember(prefs.privacyLockEnabled, prefs.privacyPinHash) { mutableStateOf(false) }
    val period = remember(today, length, first, last) {
        if (length == 0) StatsPeriod(
            runCatching { java.time.LocalDate.parse(first) }.getOrElse { java.time.LocalDate.now() },
            runCatching { java.time.LocalDate.parse(last) }.getOrElse { java.time.LocalDate.now() }
        )
        else StatsPeriod.ending(today, length)
    }
    val data by androidx.compose.runtime.key(period) {
        remember(viewModel, period) { viewModel.statsFor(period) }.collectAsStateWithLifecycle(null)
    }
    var chosenExercise by rememberSaveable { mutableStateOf<String?>(null) }
    var chosenActivity by rememberSaveable { mutableStateOf<String?>(null) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(page) { list.scrollToItem(0) }
    if (custom) CustomStatsRange(period, today, { custom = false }) {
        first = it.first.toString()
        last = it.last.toString()
        length = 0
        custom = false
    }
    if (report) CoachReportDialog(viewModel, prefs, today, period, { report = false }, onShowMessage)
    var wasEditing by rememberSaveable { mutableStateOf(false) }
    var showLogBiometricDialog by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(quickEntry) {
        if (quickEntry) {
            page = StatsPage.BODY
            showLogBiometricDialog = true
            consumeQuickEntry()
        }
    }
    var photoVaultUnlocked by remember(prefs.privacyLockEnabled, prefs.privacyPinHash) { mutableStateOf(false) }
    var showVaultPinDialog by remember { mutableStateOf(false) }
    var vaultPinInput by remember { mutableStateOf("") }
    var vaultPinError by remember { mutableStateOf<String?>(null) }

    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycle, prefs.privacyLockEnabled, prefs.privacyPinHash) {
        val watcher = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                photoVaultUnlocked = false
                vaultPinInput = ""
                vaultPinError = null
                showVaultPinDialog = false
                report = false
            }
        }
        lifecycle.lifecycle.addObserver(watcher)
        onDispose { lifecycle.lifecycle.removeObserver(watcher) }
    }
    val unitFormatter = remember(prefs.weightUnit, prefs.lengthUnit) {
        app.rynpace.github.data.preferences.ProgressUnitFormatter(
            weightUnit = prefs.weightUnit,
            lengthUnit = prefs.lengthUnit
        )
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CoreMetricScreenHeader(
            title = "Stats",
                subtitle = "RYNPACE",
            onOpenSettings = onOpenSettings,
            modifier = Modifier.widthIn(max = 720.dp)
        )
        app.rynpace.github.ui.components.RecentRemoval(
            viewModel.pendingDeletedBiometrics.collectAsStateWithLifecycle().value,
            viewModel::undoBiometricDeletion, viewModel::dismissBiometricUndo
        )

        Column(Modifier.widthIn(max = 720.dp).padding(horizontal = 16.dp)) {
            StatsChoices(StatsPage.entries.map { it.title }, page.ordinal, "stats_tab") {
                page = StatsPage.entries[it]
                photoVaultUnlocked = false
            }
        }
        val current = data
        LazyColumn(
            state = list,
            modifier = Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("stats_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("stats_period_selector") {
                val lengths = listOf(7, 30, 90, 365, 0)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatsChoices(listOf("7D", "30D", "90D", "1Y", "Custom"), lengths.indexOf(length), "stats_period") {
                        if (it == 4) custom = true else length = lengths[it]
                    }
                    Caption(period.toString())
                }
            }
            if (current != null && page == StatsPage.OVERVIEW) {
                item("overview_lead") {
                    val days = current.meals.groupBy { it.dateKey }
                    val complete = days.values.count { meals -> meals.all { it.hasEnergy } }
                    val logged = days.size
                    val previousSessions = current.workouts.count { it.session.dateKey in period.previous }
                    val change = current.sessions.size - previousSessions
                    StatsCard("Your progress") {
                        Caption(period.toString())
                        Text("${current.sessions.size} strength sessions", style = MaterialTheme.typography.headlineSmall)
                        Caption(
                            Stat.VOLUME.format(current.sessions.sumOf { it.volume }, prefs) + " · " +
                                if (previousSessions > 0) "${if (change >= 0) "+" else ""}$change sessions vs. previous ${period.count} days"
                                else "No sessions in the previous period"
                        )
                        if (!prefs.privacy.hideCalories) {
                            Text("Average intake · " + Stat.ENERGY.format(current.intake, prefs), style = MaterialTheme.typography.titleMedium)
                        }
                        Caption("$complete of ${period.count} days with measured energy · ${logged - complete} incomplete")
                        Text("Water logged · " + Stat.WATER.format(current.fluid?.toDouble(), prefs), style = MaterialTheme.typography.titleMedium)
                        when {
                            current.sessions.isEmpty() -> Button(onOpenTrain) { Text("View workouts") }
                            logged == 0 -> Button({ onOpenDiary(period.last.toString()) }) { Text("Open diary") }
                            else -> TextButton({ page = StatsPage.NUTRITION }) { Text("Review nutrition") }
                        }
                    }
                }
            }
            if (current == null) {
                item { androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()) }
            } else {
                val exercise = chosenExercise?.takeIf { it in current.exercises } ?: current.exercises.firstOrNull()
                val activity = chosenActivity?.takeIf { it in current.activities } ?: current.activities.firstOrNull()
                if (page == StatsPage.STRENGTH && exercise != null) {
                    item {
                        StatsChoices(current.exercises, current.exercises.indexOf(exercise), "stats_exercise") {
                            chosenExercise = current.exercises[it]
                        }
                    }
                }
                if (page == StatsPage.CARDIO && activity != null) {
                    item {
                        StatsChoices(current.activities, current.activities.indexOf(activity), "stats_activity") {
                            chosenActivity = current.activities[it]
                        }
                    }
                }
                    if (page == StatsPage.STRENGTH && current.workingSets.isEmpty()) item("first_session") {
                        StatsCard("No working sets in this period") {
                            Caption("Complete a set to see your strength history or choose a different period.")
                            Button(onOpenTrain) { Text("View workouts") }
                        }
                    } else item("explorer_${page.name}") {
                    val stepGoal = state.currentStepGoal ?: prefs.dailyStepGoal
                    StatsExplorer(current, page, prefs, exercise, activity, stepGoal, onOpenDiary) { report = true }
                }
                if (page == StatsPage.OVERVIEW) {
                    item { StatsSummary(current, prefs) }
                        item {
                            StatsCard("Activity · ${state.activityHeatmap90Days.size} days") {
                                val days = state.activityHeatmap90Days
                                var inspect by rememberSaveable { mutableStateOf(false) }
                                if (days.isNotEmpty()) {
                                    Caption("${days.first().dateKey} – ${days.last().dateKey} · ${days.count { it.intensity > 0 }} active days")
                                    TextButton({ inspect = !inspect }, Modifier.testTag("inspect_activity")) {
                                        Text(if (inspect) "Hide calendar" else "Inspect daily activity")
                                    }
                                    if (inspect) ActivityConsistencyHeatmapCard(days)
                                }
                            }
                        }
                    item("overview_weekly_streak_challenges") {
                        val activeDates = remember(state.activityHeatmap90Days, current.workouts, current.meals) {
                            buildSet {
                                state.activityHeatmap90Days.filter { it.intensity > 0 }.forEach { add(it.dateKey) }
                                current.workouts.forEach { add(it.session.dateKey) }
                                current.meals.forEach { add(it.dateKey) }
                            }
                        }
                        val topEx = current.workingSets
                            .groupingBy { it.exerciseName }
                            .eachCount()
                            .maxByOrNull { it.value }
                            ?.key
                        WeeklyStreakAndChallengesCard(
                            activeDateKeys = activeDates,
                            periodVolumeKg = current.sessions.sumOf { it.volume },
                            periodSessions = current.sessions.size,
                            periodLoggedFoodDays = current.meals.map { it.dateKey }.distinct().size,
                            topExerciseName = topEx,
                            today = today,
                            weightUnit = prefs.weightUnit
                        )
                    }
                    if (!prefs.privacy.hideCalories) item {
                        StatsCard("Calorie intake · ${StatsPeriod.ending(today, 7)}") {
                            val target = state.calorieTarget
                            Caption(target?.let { "Goal · $it kcal" } ?: "No configured target", Modifier.testTag("stats_calorie_adherence_goal"))
                            val week = StatsPeriod.ending(today, 7)
                            val meals = remember(viewModel, week) { viewModel.statsFor(week) }
                                .collectAsStateWithLifecycle(null).value
                            if (meals != null) {
                                val trend = remember(meals, prefs) { meals.trend(Stat.ENERGY, prefs, null, null) }
                                TrendChart(trend, null, null, prefs, target?.toDouble(), onOpenDiary, "calorie_chart")
                            }
                        }
                    }
                    if (current.workingSets.isNotEmpty()) item { Records(current, prefs) }
                }
                if (page == StatsPage.STRENGTH && current.workingSets.isNotEmpty()) {
                    item { Records(current, prefs) }
                    item {
                        StatsCard("Working sets by muscle · period") {
                            val groups = current.workingSets.groupingBy { normalizeMuscleBucket(it.muscleGroup) }.eachCount()
                            if (groups.isEmpty()) Caption("No working sets yet")
                            groups.forEach { (label, count) -> Text("$label · $count") }
                        }
                    }
                    if (showMuscleBenchmarks(prefs, state.weeklyMuscleVolumes)) item {
                        Caption(androidx.compose.ui.res.stringResource(
                            app.rynpace.github.R.string.ux_muscle_interval, StatsPeriod.ending(today, 7).toString()
                        ))
                        WeeklyMuscleVolumeCard(state.weeklyMuscleVolumes)
                    }
                }
                if (page == StatsPage.CARDIO) item { CardioRecords(current, activity, prefs, onOpenTrain) }
                if (page == StatsPage.NUTRITION) item {
                    StatsCard("Label coverage") {
                        Text("${current.incomplete} incomplete of ${current.meals.size} foods")
                        Caption("Inspect a date for contributing foods, sorted by recorded amount. A missing label cannot establish a deficiency.")
                        OutlinedButton({ onOpenDiary(period.last.toString()) }) { Text("Open diary · ${period.last}") }
                    }
                }
                if (page == StatsPage.RECOVERY) item {
                    StatsCard("Recovery and performance") {
                        Caption("Sleep hours and resting pulse come from measurements. Soreness is self-rated from 1 (fresh) to 5 (very sore). Readiness is an estimate from daily check-ins.")
                        Caption("Volume is weight × reps for completed working sets. Trends can move together for many reasons. Missing days are left blank.")
                    }
                }
                if (page == StatsPage.BODY) {
                    item { BodyMilestones(current, exercise, prefs, onSetBodyPreferences) }
                    item(key = "stats_scale_vs_trend_weight") {
                        ScaleVsTrendWeightCard(
                            biometrics = state.biometrics,
                            weightUnit = prefs.weightUnit
                        )
                    }
                    if (!prefs.hideWeightGoal) item {
                        GoalWeightEtaCard(state.latestWeightKg, prefs.goalWeightKg, supportedRate(state, today), prefs.weightUnit, onSetGoalWeightKg)
                    }
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val proteinInk = app.rynpace.github.ui.theme.RynpaceTheme.colors.proteinInk
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MonitorWeight,
                                            contentDescription = null,
                                            tint = proteinInk,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Biometrics & Measurements",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Button(
                                        onClick = { showLogBiometricDialog = true },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("log_biometric_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Log")
                                    }
                                }

                                if (current.measurements.isNotEmpty()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    var allMeasurements by remember { mutableStateOf(false) }
                                    val logs = current.measurements.asReversed()
                                    if (logs.size > 6) TextButton({ allMeasurements = !allMeasurements }) {
                                        Text(if (allMeasurements) "Show recent" else "All ${logs.size} measurements")
                                    }
                                    logs.take(if (allMeasurements) logs.size else 6).forEach { entry ->
                                        val metricsText = buildList {
                                            entry.weightKg?.let { add(unitFormatter.formatWeightFromKg(it)) }
                                            entry.bodyFatPct?.let { add(String.format(Locale.US, "%.1f%% BF", it)) }
                                            entry.waistCm?.let { add("Waist ${unitFormatter.formatLengthFromCm(it)}") }
                                            entry.chestCm?.let { add("Chest ${unitFormatter.formatLengthFromCm(it)}") }
                                            entry.armsCm?.let { add("Arms ${unitFormatter.formatLengthFromCm(it)}") }
                                            entry.thighsCm?.let { add("Thighs ${unitFormatter.formatLengthFromCm(it)}") }
                                            entry.shouldersCm?.let { add("Shoulders ${unitFormatter.formatLengthFromCm(it)}") }
                                            entry.restingHrBpm?.let { add("$it bpm") }
                                            entry.sleepHours?.let { add(String.format(Locale.US, "%.1f h sleep", it)) }
                                            if (entry.notes.isNotBlank()) add(entry.notes)
                                        }.joinToString(" • ")

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = CoreMetricDomain.formatDisplayDate(entry.dateKey) + " · " + entry.sourceLabel() +
                                                        if (entry.recordedAtEpochMs > 0) " · " + android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(entry.recordedAtEpochMs)) else "",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = metricsText,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(onClick = confirmRemoval(entry.id, "measurements for ${entry.dateKey}", "All values in this measurement entry will be removed. Health Connect records stay unchanged.") { viewModel.deleteBiometric(entry.id) }) {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteOutline,
                                                    contentDescription = "Delete biometric entry",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val proteinInk = app.rynpace.github.ui.theme.RynpaceTheme.colors.proteinInk
                        val requiresPinVault = prefs.privacyLockEnabled && prefs.privacyPinHash.isNotBlank()
                        val isVaultLocked = requiresPinVault && !photoVaultUnlocked
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = proteinInk.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, proteinInk.copy(alpha = 0.30f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("photo_vault_badge")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Shield,
                                            contentDescription = null,
                                            tint = proteinInk,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column {
                                            Text(
                                                text = "Private App Vault • Hidden from Phone Gallery",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = proteinInk
                                            )
                                            Text(
                                                text = if (requiresPinVault) {
                                                    if (isVaultLocked) "PIN-locked for extra privacy" else "Vault unlocked for this session"
                                                } else {
                                                    "Stored in isolated app files (enable Privacy PIN in Settings to lock)"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (requiresPinVault && !isVaultLocked) {
                                        TextButton(
                                            onClick = { photoVaultUnlocked = false },
                                            modifier = Modifier.testTag("lock_photo_vault_btn")
                                        ) {
                                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Lock")
                                        }
                                    }
                                }
                            }

                            if (isVaultLocked) {
                                Card(
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "Locked photo vault",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Text(
                                            text = "Progress Photo Vault Locked",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                        Text(
                                            text = "${state.progressPhotos.size} private photo(s) protected inside Rynpace's isolated vault.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = {
                                                vaultPinInput = ""
                                                vaultPinError = null
                                                showVaultPinDialog = true
                                            },
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("unlock_photo_vault_btn"),
                                            shape = RoundedCornerShape(14.dp)
                                        ) {
                                            Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Unlock Photo Vault")
                                        }
                                    }
                                }
                            }
                            ProgressPhotosCard(
                                locked = isVaultLocked,
                                photos = state.progressPhotos,
                                latestWeightKg = state.latestWeightKg,
                                weightUnit = prefs.weightUnit,
                                onPhotoAdded = { path, pose, weightKg, note ->
                                    viewModel.addProgressPhoto(path, pose, weightKg, note)
                                    onShowMessage("Progress photo saved privately in isolated vault.")
                                },
                                onDeletePhoto = { photo ->
                                    viewModel.deleteProgressPhoto(photo, context)
                                    onShowMessage("Progress photo removed.")
                                },
                                onShowMessage = onShowMessage,
                                onReplacePhoto = { photo, newManagedPath ->
                                    viewModel.replaceProgressPhotoFile(photo, newManagedPath, context)
                                    onShowMessage("Progress photo restored with new image.")
                                }
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (showLogBiometricDialog) {
        val restarting = remember { viewModel.measurementDraft == null && wasEditing }
        val draft = remember { viewModel.measurementDraft ?: MeasurementDraft().also { viewModel.measurementDraft = it } }
        androidx.compose.runtime.LaunchedEffect(Unit) { wasEditing = true }
        LogBiometricDialog(
            draft = draft,
            restarting = restarting,
            weightUnit = prefs.weightUnit,
            lengthUnit = prefs.lengthUnit,
            onDismiss = {
                viewModel.measurementDraft = null
                wasEditing = false
                showLogBiometricDialog = false
            },
            onSave = { validated ->
                viewModel.saveBiometric(validated)
            },
            onSaveConfirmed = {
                viewModel.measurementDraft = null
                wasEditing = false
                onShowMessage("Biometrics & tape measurements logged.")
                showLogBiometricDialog = false
            }
        )
    }

    if (showVaultPinDialog) {
        var vaultThrottle by remember(context) {
            mutableStateOf(
                app.rynpace.github.data.platform.PrivacyLockThrottleStore.load(
                    context = context,
                    scope = app.rynpace.github.data.platform.PrivacyLockThrottleStore.SCOPE_PHOTO_VAULT,
                    nowElapsedMs = android.os.SystemClock.elapsedRealtime()
                )
            )
        }
        var vaultNowMs by remember {
            androidx.compose.runtime.mutableLongStateOf(android.os.SystemClock.elapsedRealtime())
        }
        val vaultLockedOut = vaultThrottle.isLockedOut(vaultNowMs)
        androidx.compose.runtime.LaunchedEffect(vaultThrottle.lockedUntilEpochMs) {
            while (android.os.SystemClock.elapsedRealtime() < vaultThrottle.lockedUntilEpochMs) {
                vaultNowMs = android.os.SystemClock.elapsedRealtime()
                kotlinx.coroutines.delay(500L)
            }
            vaultNowMs = android.os.SystemClock.elapsedRealtime()
        }
        AlertDialog(
            onDismissRequest = { showVaultPinDialog = false },
            title = { Text("Unlock Progress Photo Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter your Rynpace Privacy PIN to view isolated progress photos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = vaultPinInput,
                        onValueChange = { next ->
                            vaultPinInput = next.filter { it.isDigit() }.take(6)
                            if (!vaultLockedOut) vaultPinError = null
                        },
                        enabled = !vaultLockedOut,
                        label = { Text("Privacy PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = vaultLockedOut || vaultPinError != null,
                        supportingText = {
                            val msg = if (vaultLockedOut) vaultThrottle.buildFeedbackMessage(vaultNowMs) else vaultPinError
                            if (!msg.isNullOrBlank()) Text(msg)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !vaultLockedOut && vaultPinInput.length >= 4,
                    onClick = {
                        val now = android.os.SystemClock.elapsedRealtime()
                        vaultNowMs = now
                        if (vaultThrottle.isLockedOut(now)) {
                            vaultPinError = vaultThrottle.buildFeedbackMessage(now)
                            return@Button
                        }
                        if (PinHashHelper.verifyPin(vaultPinInput, prefs.privacyPinHash)) {
                            vaultThrottle = vaultThrottle.reset()
                            app.rynpace.github.data.platform.PrivacyLockThrottleStore.clear(
                                context = context,
                                scope = app.rynpace.github.data.platform.PrivacyLockThrottleStore.SCOPE_PHOTO_VAULT
                            )
                            photoVaultUnlocked = true
                            showVaultPinDialog = false
                        } else {
                            vaultThrottle = vaultThrottle.recordFailure(now)
                            app.rynpace.github.data.platform.PrivacyLockThrottleStore.save(
                                context = context,
                                scope = app.rynpace.github.data.platform.PrivacyLockThrottleStore.SCOPE_PHOTO_VAULT,
                                state = vaultThrottle,
                                nowElapsedMs = now
                            )
                            vaultPinError = vaultThrottle.buildFeedbackMessage(now)
                            vaultPinInput = ""
                        }
                    }
                ) {
                    Text("Unlock")
                }
            },
            dismissButton = {
                TextButton(onClick = { showVaultPinDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
internal fun LogBiometricDialog(
    draft: MeasurementDraft,
    restarting: Boolean,
    weightUnit: WeightUnit,
    lengthUnit: LengthUnit,
    onDismiss: () -> Unit,
    onSave: suspend (BiometricValidatedValues) -> Result<Long>,
    onSaveConfirmed: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var weight by draft.weight
    var bodyFat by draft.bodyFat
    var waist by draft.waist
    var chest by draft.chest
    var arms by draft.arms
    var thighs by draft.thighs
    var shoulders by draft.shoulders
    var rhr by draft.rhr
    var sleep by draft.sleep
    var notes by draft.notes

    var fieldErrors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var generalError by remember { mutableStateOf<String?>(
        if (restarting) "This private draft expired when the app restarted. Re-enter your measurements or cancel." else null
    ) }
    var isSaving by remember { mutableStateOf(false) }

    val anyFilled = listOf(weight, bodyFat, waist, chest, arms, thighs, shoulders, rhr, sleep).any { it.isNotBlank() }

    fun clearError(key: String) {
        if (key in fieldErrors) fieldErrors = fieldErrors - key
        if (generalError != null) generalError = null
    }

    app.rynpace.github.ui.ScrollableFormDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Log Biometrics & Tape") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                generalError?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("biometric_form_error")
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = weight,
                        onValueChange = { weight = it; clearError("weight") },
                        label = { Text("Weight (${weightUnit.label})") },
                        singleLine = true,
                        isError = fieldErrors.containsKey("weight"),
                        supportingText = fieldErrors["weight"]?.let { msg -> { Text(msg) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("biometric_weight_input")
                    )
                    OutlinedTextField(
                        value = bodyFat,
                        onValueChange = { bodyFat = it; clearError("bodyFat") },
                        label = { Text("Body Fat (%)") },
                        singleLine = true,
                        isError = fieldErrors.containsKey("bodyFat"),
                        supportingText = fieldErrors["bodyFat"]?.let { msg -> { Text(msg) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("biometric_bodyfat_input")
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = waist,
                        onValueChange = { waist = it; clearError("waist") },
                        label = { Text("Waist (${lengthUnit.label})") },
                        singleLine = true,
                        isError = fieldErrors.containsKey("waist"),
                        supportingText = fieldErrors["waist"]?.let { msg -> { Text(msg) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = chest,
                        onValueChange = { chest = it; clearError("chest") },
                        label = { Text("Chest (${lengthUnit.label})") },
                        singleLine = true,
                        isError = fieldErrors.containsKey("chest"),
                        supportingText = fieldErrors["chest"]?.let { msg -> { Text(msg) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = arms,
                        onValueChange = { arms = it; clearError("arms") },
                        label = { Text("Arms (${lengthUnit.label})") },
                        singleLine = true,
                        isError = fieldErrors.containsKey("arms"),
                        supportingText = fieldErrors["arms"]?.let { msg -> { Text(msg) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = thighs,
                        onValueChange = { thighs = it; clearError("thighs") },
                        label = { Text("Thighs (${lengthUnit.label})") },
                        singleLine = true,
                        isError = fieldErrors.containsKey("thighs"),
                        supportingText = fieldErrors["thighs"]?.let { msg -> { Text(msg) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = shoulders,
                        onValueChange = { shoulders = it; clearError("shoulders") },
                        label = { Text("Shoulders (${lengthUnit.label})") },
                        singleLine = true,
                        isError = fieldErrors.containsKey("shoulders"),
                        supportingText = fieldErrors["shoulders"]?.let { msg -> { Text(msg) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = rhr,
                        onValueChange = { rhr = it; clearError("rhr") },
                        label = { Text("Resting HR") },
                        singleLine = true,
                        isError = fieldErrors.containsKey("rhr"),
                        supportingText = fieldErrors["rhr"]?.let { msg -> { Text(msg) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = sleep,
                    onValueChange = { sleep = it; clearError("sleep") },
                    label = { Text("Sleep Duration (hours)") },
                    singleLine = true,
                    isError = fieldErrors.containsKey("sleep"),
                    supportingText = fieldErrors["sleep"]?.let { msg -> { Text(msg) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("biometric_notes_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isSaving) return@Button
                    val result = BiometricFormValidator.validate(
                        input = BiometricFormInput(
                            weight = weight,
                            bodyFat = bodyFat,
                            waist = waist,
                            chest = chest,
                            arms = arms,
                            thighs = thighs,
                            shoulders = shoulders,
                            rhr = rhr,
                            sleep = sleep,
                            notes = notes
                        ),
                        weightUnit = weightUnit,
                        lengthUnit = lengthUnit
                    )
                    if (!result.isValid || result.values == null) {
                        fieldErrors = result.fieldErrors
                        generalError = result.generalError
                        return@Button
                    }
                    fieldErrors = emptyMap()
                    generalError = null
                    isSaving = true
                    scope.launch {
                        val saveOutcome = onSave(result.values)
                        isSaving = false
                        saveOutcome.onSuccess {
                            onSaveConfirmed()
                        }.onFailure { err ->
                            generalError = err.message?.takeIf { it.isNotBlank() }
                                ?: "Failed to save biometrics. Your entries were kept so you can retry."
                        }
                    }
                },
                enabled = anyFilled && !isSaving,
                modifier = Modifier.testTag("biometric_save_button")
            ) {
                Text(if (isSaving) "Saving…" else "Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving
            ) { Text("Cancel") }
        }
    )
}
