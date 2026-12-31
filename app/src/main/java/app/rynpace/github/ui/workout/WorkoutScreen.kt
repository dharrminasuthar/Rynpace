package app.rynpace.github.ui.workout

import app.rynpace.github.ui.categoryLabel
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import app.rynpace.github.ui.confirmRemoval
import androidx.compose.ui.semantics.*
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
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
import java.time.LocalDate
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Bolt
import app.rynpace.github.R
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.UnifiedFitnessIntelligence
import app.rynpace.github.data.local.CardioSessionEntity
import app.rynpace.github.data.local.CustomExerciseEntity
import app.rynpace.github.data.local.InjuryPainLogEntity
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.platform.ShareCardGenerator
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.WeightUnit
import kotlinx.coroutines.launch
import app.rynpace.github.ui.components.BoundedDrawableImage
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.filled.Pause
import app.rynpace.github.ui.components.CoreMetricScreenHeader
import app.rynpace.github.ui.components.EditorialImageHeroCard
import app.rynpace.github.ui.components.LocalAiHubController
import app.rynpace.github.ui.components.SegmentedSubTabBar
import app.rynpace.github.ui.theme.HeroObsidianStart
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.ObsidianDockBg
import app.rynpace.github.ui.theme.OnPlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaMagentaFill
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.RynpaceTheme
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import kotlinx.coroutines.delay

import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutScreen(
    viewModel: WorkoutViewModel,
    prefs: UserPreferences,
    onOpenSettings: () -> Unit,
    onToggleRestVibration: (Boolean) -> Unit,
    onToggleVoiceCues: (Boolean) -> Unit,
    onVibrateTap: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    requestedDay: String? = null,
    onDaySelected: (String) -> Unit = {},
    onDayRequestHandled: () -> Unit = {},
    onTimerSheetVisibilityChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val contextLabels = androidx.compose.ui.platform.LocalResources.current
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val savedRoutines by viewModel.routines.collectAsStateWithLifecycle()
    val customExercises by viewModel.customExercises.collectAsStateWithLifecycle()
    val cardioSessions by viewModel.cardioSessions.collectAsStateWithLifecycle()
    val activeInjuries by viewModel.activeInjuries.collectAsStateWithLifecycle()
    val activeWorkout by viewModel.activeWorkout.collectAsStateWithLifecycle()
    val completedSummary by viewModel.completedSummary.collectAsStateWithLifecycle()
    val durationAnomalyPrompt by viewModel.durationAnomalyPrompt.collectAsStateWithLifecycle()
    val draftRecoveryPrompt by viewModel.draftRecoveryPrompt.collectAsStateWithLifecycle()
    val restState = viewModel.restTimer.collectAsStateWithLifecycle()
    val intervalTimerState = viewModel.intervalTimer.collectAsStateWithLifecycle()
    val outdoorCardioState = viewModel.outdoorCardio.collectAsStateWithLifecycle()
    val clockState = viewModel.stopwatch.collectAsStateWithLifecycle()
    val timing by remember(restState, clockState) {
        derivedStateOf { restState.value.isActive || clockState.value.isRunning }
    }
    val statusMsg by viewModel.statusMessage.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                scope.launch { viewModel.flushDraftNow() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) } // Today, Week, Library, History, Cardio
    var showExercisePicker by rememberSaveable { mutableStateOf(false) }
    var showCreateCustomExercise by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var showUncheckedFinishPrompt by remember { mutableStateOf(false) }
    var sessionToDelete by remember { mutableStateOf<WorkoutSessionWithSets?>(null) }
    var showPlateCalcDialog by remember { mutableStateOf(false) }
    var showProToolsDialog by rememberSaveable { mutableStateOf(false) }
    var showFocusOverlay by rememberSaveable { mutableStateOf(false) }
    var showLogCardioDialog by remember { mutableStateOf(false) }
    var showGymTimerSheet by remember { mutableStateOf(false) }
    var gymTimerInitialMode by remember { mutableIntStateOf(0) }
    var guideExercise by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    var selectedMuscleFilter by rememberSaveable { mutableStateOf("All") }

    var todayKey by rememberSaveable { mutableStateOf(CoreMetricDomain.todayDateKey()) }
    LaunchedEffect(Unit) {
        while (true) {
            todayKey = CoreMetricDomain.todayDateKey()
            kotlinx.coroutines.delay(60_000L)
        }
    }
    val today = runCatching { LocalDate.parse(todayKey) }.getOrElse { LocalDate.now() }
    var dayKey by rememberSaveable(todayKey) { mutableStateOf(todayKey) }
    LaunchedEffect(requestedDay) {
        if (requestedDay != null) {
            dayKey = requestedDay
            selectedSubTab = 0
            onDayRequestHandled()
        }
    }
    LaunchedEffect(dayKey) { if (requestedDay == null) onDaySelected(dayKey) }
    val date = runCatching { LocalDate.parse(dayKey) }.getOrElse { today }
    val catalog = remember(savedRoutines) { PlanRoutine.catalog(savedRoutines) }
    val plan = remember(catalog, prefs.weeklySplitScheduleJson) {
        TrainingPlan.read(prefs.weeklySplitScheduleJson).bind(catalog)
    }
    val undo by viewModel.planUndo.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf("") }
    var swapId by rememberSaveable { mutableStateOf<Long?>(null) }
    var swapName by rememberSaveable { mutableStateOf("") }
    var swapGroup by rememberSaveable { mutableStateOf("") }
    var showMobilitySheet by rememberSaveable { mutableStateOf(false) }
    var setTypePickerTarget by remember { mutableStateOf<Triple<Long, Long, String>?>(null) }

    LaunchedEffect(statusMsg) {
        statusMsg?.let {
            onShowMessage(it)
            viewModel.consumeStatusMessage()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        if (activeWorkout.isActive) {
            var reviewingWeek by rememberSaveable(activeWorkout.sessionUuid) { mutableStateOf(false) }
            if (reviewingWeek) {
                AlertDialog(
                    onDismissRequest = { reviewingWeek = false },
                    title = { Text(stringResource(R.string.ux_week_review)) },
                    text = {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(7) { index ->
                                val day = today.plusDays((index + 1 - today.dayOfWeek.value).toLong())
                                Column {
                                    Text(day.caption(), style = MaterialTheme.typography.labelMedium)
                                    Text(plan.slot(day).titleText(catalog), style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton({ reviewingWeek = false }) { Text(stringResource(R.string.ux_done)) } }
                )
            }
            ActiveWorkoutView(
                viewWeek = { reviewingWeek = true },
                onSimpleModeChange = viewModel::setSimpleSetEntry,
                onPauseWorkout = viewModel::pauseActiveWorkout,
                onResumeWorkout = viewModel::resumeRecoveredWorkout,
                onOpenFocusView = { showFocusOverlay = true },
                state = activeWorkout,
                prefs = prefs,
                activeInjuries = activeInjuries,
                restState = restState,
                clockState = clockState,
                onTitleChange = viewModel::updateWorkoutTitle,
                onNotesChange = viewModel::updateWorkoutNotes,
                onEditingDurationChange = viewModel::updateEditingDurationMinutes,
                onQuickLogShorthand = { raw ->
                    onVibrateTap()
                    viewModel.logQuickShorthandSet(raw, prefs.weightUnit, prefs.defaultRestSeconds)
                },
                onAddExerciseClick = { showExercisePicker = true },
                onPlateCalcClick = { showPlateCalcDialog = true },
                onSaveAsRoutineClick = { viewModel.saveCurrentWorkoutAsRoutine() },
                onShowExerciseGuide = { name, group -> guideExercise = name to group },
                onSwapExercise = { exId, newName, newMuscle ->
                    onVibrateTap()
                    swapName = newName
                    swapGroup = newMuscle
                    swapId = exId
                },
                onRemoveExercise = viewModel::removeExercise,
                onCycleSuperset = viewModel::cycleSupersetGroup,
                onApplyOverload = { exId ->
                    onVibrateTap()
                    viewModel.applyProgressiveOverload(exId)
                },
                onGenerateWarmups = { exId ->
                    onVibrateTap()
                    viewModel.generateWarmupSets(exId, prefs.weightUnit)
                },
                onAddSet = viewModel::addSet,
                onUpdateSet = { exId, setId, weightInput, reps ->
                    viewModel.updateSet(exId, setId, weightInput, reps, prefs.weightUnit)
                },
                onCycleSetType = { exId, setId ->
                    onVibrateTap()
                    viewModel.cycleSetType(exId, setId)
                },
                onOpenSetTypePicker = { exId, setId, currentType ->
                    onVibrateTap()
                    setTypePickerTarget = Triple(exId, setId, currentType)
                },
                onUpdateSetRpe = viewModel::updateSetRpe,
                onToggleComplete = { exId, setId ->
                    onVibrateTap()
                    viewModel.toggleSetCompleted(exId, setId, prefs.defaultRestSeconds)
                },
                onRemoveSet = viewModel::removeSet,
                onStartRest = { sec ->
                    onVibrateTap()
                    viewModel.startRestTimer(sec)
                },
                onTogglePauseRest = {
                    onVibrateTap()
                    viewModel.togglePauseRestTimer()
                },
                onAdjustRest = { delta ->
                    onVibrateTap()
                    viewModel.adjustRestTimer(delta)
                },
                onStopRest = {
                    onVibrateTap()
                    viewModel.stopRestTimer()
                },
                onToggleStopwatch = {
                    onVibrateTap()
                    viewModel.toggleStopwatch()
                },
                onOpenFullTimerSheet = { mode ->
                    gymTimerInitialMode = mode
                    showGymTimerSheet = true
                },
                onDiscardClick = { showDiscardConfirm = true },
                onSaveClick = {
                    val hasUncheckedSets = activeWorkout.exercises.any { ex ->
                        ex.sets.any { set -> !set.completed && (set.reps.toIntOrNull() ?: 0) > 0 }
                    }
                    if (hasUncheckedSets) {
                        showUncheckedFinishPrompt = true
                    } else {
                        viewModel.finishAndSaveWorkout(prefs.weightUnit, includeUncheckedSets = false)
                    }
                }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                CoreMetricScreenHeader(
                    title = stringResource(R.string.tracking_train),
                    subtitle = stringResource(R.string.app_name).uppercase(),
                    onOpenSettings = onOpenSettings,
                    trailingContent = {
                        IconButton(
                            onClick = {
                                gymTimerInitialMode = if (!restState.value.isActive && clockState.value.isRunning) 1 else 0
                                showGymTimerSheet = true
                            },
                            modifier = Modifier.testTag("open_gym_timer_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Timer,
                                contentDescription = stringResource(R.string.a11y_open_rest_timer_stopwatch),
                                tint = if (timing) {
                                    ProteinEmerald
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                        IconButton(
                            onClick = { showProToolsDialog = true },
                            modifier = Modifier.testTag("open_pro_strength_lab_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = stringResource(R.string.a11y_open_pro_strength_lab),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                )

                androidx.activity.compose.BackHandler(enabled = selectedSubTab != 0 && page.isEmpty()) {
                    selectedSubTab = 0
                }
                TrainingTabs(selectedSubTab) { selectedSubTab = it }
                if (undo != null && selectedSubTab < 2) {
                    TextButton(onClick = viewModel::undoPlan, modifier = Modifier.testTag("undo_plan")) {
                        Text(stringResource(R.string.tr_undo))
                    }
                }
                app.rynpace.github.ui.components.RynpaceTabAnimatedContent(
                    targetState = selectedSubTab,
                    modifier = Modifier.weight(1f)
                ) { activeSubTab ->
                when (activeSubTab) {
                    0, 3 -> WorkoutsSubTab(
                        sessions = sessions,
                        history = activeSubTab == 3,
                        header = {
                            if (prefs.weeklySplitScheduleJson.isBlank()) {
                                Text(stringResource(R.string.ux_suggested_week), style = MaterialTheme.typography.labelMedium)
                            }
                            DayHeader(
                                today, date, plan, catalog, prefs.avatarGender,
                                { dayKey = it.toString() }, { page = it },
                                { viewModel.startEmptySession() },
                                { routine -> viewModel.startRoutineWorkout(routine.title, routine.specs, prefs.weightUnit) },
                                { name, group -> guideExercise = name to group }
                            )
                        },
                        cardioCount = cardioSessions.size,
                        prefs = prefs,
                        restState = restState,
                        clockState = clockState,
                        onOpenTimerSheet = { mode ->
                            gymTimerInitialMode = mode
                            showGymTimerSheet = true
                        },
                        onStartWorkout = { title -> if (title == "Strength Session") viewModel.startEmptySession() else viewModel.startWorkout(title) },
                        onViewPlans = { selectedSubTab = 1 },
                        onCloneSession = { item -> viewModel.clonePastWorkout(item, prefs.weightUnit) },
                        onEditSession = { item -> viewModel.editPastWorkout(item, prefs.weightUnit) },
                        onShareSession = { item ->
                            scope.launch {
                                ShareCardGenerator.shareWorkoutSummaryCard(context, item, prefs.weightUnit)
                                    .onFailure { onShowMessage(contextLabels.getString(R.string.tracking_share_workout_error, it.localizedMessage.orEmpty())) }
                            }
                        },
                        onDeleteSession = { sessionToDelete = it },
                        onInspectExercise = { name, group -> guideExercise = name to group },
                        onJumpToCardio = { selectedSubTab = 4 },
                        onOpenMobility = { showMobilitySheet = true }
                    )

                    1 -> {
                        val checkIns by viewModel.recentCheckIns.collectAsStateWithLifecycle()
                        TrainingWeek(today, date, plan, catalog, { dayKey = it.toString() }, { page = it }, suggestions = {
                            SuggestedWeek(today, plan, prefs.weeklySplitScheduleJson, catalog, sessions, checkIns,
                                TrainingKit.read(prefs.trainingKitJson).active, activeInjuries, viewModel)
                        }) { viewModel.startEmptySession() }
                    }
                    2 -> ProgramsAndLibrarySubTab(
                        savedRoutines = savedRoutines,
                        customExercises = customExercises,
                        onRename = viewModel::renameRoutine,
                        avatarGender = prefs.avatarGender,
                        onSelectAvatarGender = viewModel::setAvatarGender,
                        selectedMuscleFilter = selectedMuscleFilter,
                        onSelectMuscleFilter = { selectedMuscleFilter = it },
                        onStartRoutine = { name, specs ->
                            viewModel.startRoutineWorkout(name, specs, prefs.weightUnit)
                        },
                        onDeleteRoutine = viewModel::deleteRoutine,
                        onOpenCreateCustomExercise = { showCreateCustomExercise = true },
                        onDeleteCustomExercise = viewModel::deleteCustomExercise,
                        onOpenExerciseGuide = { name, group -> guideExercise = name to group }
                    )

                    else -> CardioAndHiitSubTab(
                        cardioSessions = cardioSessions,
                        prefs = prefs,
                        intervalTimerState = intervalTimerState,
                        outdoorCardioState = outdoorCardioState,
                        onOpenLogCardio = { showLogCardioDialog = true },
                        onSelectOutdoorActivity = viewModel::selectOutdoorCardioActivity,
                        onAddOutdoorDistance = viewModel::addOutdoorCardioDistance,
                        onRecordOutdoorSplit = viewModel::recordOutdoorCardioSplit,
                        onToggleOutdoorTimer = viewModel::toggleOutdoorCardioTimer,
                        onSaveOutdoorSession = { viewModel.saveOutdoorCardioSessionAndReset(prefs.distanceUnit) },
                        onResetOutdoorSession = viewModel::resetOutdoorCardioSession,
                        onSelectIntervalPreset = viewModel::selectIntervalPreset,
                        onToggleIntervalTimer = viewModel::toggleIntervalTimer,
                        onResetIntervalTimer = viewModel::resetIntervalTimer,
                        onSaveIntervalSession = viewModel::saveIntervalSessionAndReset,
                        onDeleteCardio = viewModel::deleteCardio
                    )
                }
                }
            }
        }
    }

    draftRecoveryPrompt?.let { recovery ->
        var durationInput by remember(recovery) {
            mutableStateOf(recovery.suggestedDurationMinutes.toString())
        }
        val parsedMin = durationInput.toIntOrNull()?.coerceIn(1, 720)
        AlertDialog(
            onDismissRequest = { viewModel.resumeRecoveredWorkout() },
            modifier = Modifier.testTag("workout_draft_recovery_dialog"),
            title = {
                Text(if (recovery.wasPaused) stringResource(R.string.feature_choice_paused_workout_found) else stringResource(R.string.feature_choice_resume_interrupted_workout))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = pluralStringResource(R.plurals.feature_recovery_summary, recovery.exerciseCount, recovery.workoutTitle, recovery.exerciseCount, recovery.completedSetCount, recovery.totalSetCount),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("workout_recovery_progress_text")
                    )
                    Text(
                        text = stringResource(R.string.feature_last_activity, WorkoutDraftMath.formatDurationLabel(recovery.absenceMinutes.coerceAtLeast(1)), WorkoutDraftMath.formatDurationLabel(recovery.elapsedMinutes)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = durationInput,
                        onValueChange = { durationInput = it.filter { ch -> ch.isDigit() }.take(3) },
                        label = { Text(stringResource(R.string.ui_adjust_duration_minutes)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("workout_recovery_duration_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val mins = parsedMin ?: recovery.suggestedDurationMinutes
                                viewModel.adjustRecoveredDuration(mins)
                            },
                            enabled = parsedMin != null,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("workout_recovery_adjust_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.ui_adjust_duration), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { viewModel.discardWorkout() },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("workout_recovery_discard_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                        ) {
                            Text(stringResource(R.string.ui_discard), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.resumeRecoveredWorkout() },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("workout_recovery_resume_button")
                ) {
                    Text(stringResource(R.string.ui_resume))
                }
            }
        )
    }

    if (page.isNotEmpty() && !activeWorkout.isActive) {
        PlanEditor(page, date, plan, catalog,
            guideExercises + customExercises.map { app.rynpace.github.data.ExerciseTemplate(it.name, it.muscleGroup) },
            prefs, viewModel) { page = "" }
    }
    val swapTarget = activeWorkout.exercises.firstOrNull { it.localId == swapId }
    if (swapTarget != null) {
        TrainingSwaps(swapTarget,
            swapName.takeIf { it.isNotBlank() }?.let { app.rynpace.github.data.ExerciseTemplate(it, swapGroup) },
            prefs, viewModel, activeInjuries, sessions) {
            swapId = null
            swapName = ""
        }
    }

    if (showMobilitySheet) {
        val routine = CoreMetricDomain.mobilityRoutines.first()
        ModalBottomSheet(
            onDismissRequest = { showMobilitySheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            app.rynpace.github.ui.wellness.MobilityRoutinePlayerSheet(
                routine = routine,
                onCompleted = { title ->
                    onShowMessage(title)
                    showMobilitySheet = false
                },
                onDismiss = { showMobilitySheet = false }
            )
        }
    }

    setTypePickerTarget?.let { (exId, setId, currentType) ->
        SetTypePickerSheet(
            currentType = currentType,
            onSelect = { chosen ->
                onVibrateTap()
                viewModel.setSetType(exId, setId, chosen)
            },
            onDismiss = { setTypePickerTarget = null }
        )
    }

    if (showExercisePicker) {
        val pickerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showExercisePicker = false },
            sheetState = pickerSheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            ExercisePickerModalContent(
                customExercises = customExercises,
                avatarGender = prefs.avatarGender,
                onSelectAvatarGender = viewModel::setAvatarGender,
                onSelectExercise = { template ->
                    viewModel.addExercise(template, prefs.weightUnit)
                    showExercisePicker = false
                },
                onCreateCustomClick = {
                    showExercisePicker = false
                    showCreateCustomExercise = true
                },
                onDismissSheet = { showExercisePicker = false }
            )
        }
    }

    if (showCreateCustomExercise) {
        CreateCustomExerciseDialog(
            onDismiss = { showCreateCustomExercise = false },
            onSave = { name, muscle, equipment, notes ->
                viewModel.createCustomExercise(
                    name = name,
                    muscleGroup = muscle,
                    equipment = equipment,
                    notes = notes,
                    addToActiveWorkout = activeWorkout.isActive,
                    weightUnit = prefs.weightUnit
                )
                showCreateCustomExercise = false
            }
        )
    }

    completedSummary?.let { summary ->
        PostWorkoutSummaryDialog(
            summary = summary,
            prefs = prefs,
            onShareCard = {
                scope.launch {
                    ShareCardGenerator.shareWorkoutSummaryCard(context, summary.sessionWithSets, prefs.weightUnit)
                        .onFailure { onShowMessage(contextLabels.getString(R.string.tracking_share_workout_error, it.localizedMessage.orEmpty())) }
                }
            },
            onDismiss = viewModel::dismissCompletedSummary
        )
    }

    if (!showExercisePicker) {
        guideExercise?.let { (name, group) ->
            ExerciseFormGuideSheet(
                exerciseName = name,
                muscleGroup = group,
                avatarGender = prefs.avatarGender,
                onSelectAvatarGender = viewModel::setAvatarGender,
                onDismiss = { guideExercise = null }
            )
        }
    }

    if (showPlateCalcDialog) {
        BarbellPlateCalculatorDialog(
            weightUnit = prefs.weightUnit,
            defaultBarWeightKg = prefs.defaultBarWeightKg,
            onDismiss = { showPlateCalcDialog = false }
        )
    }

    if (showProToolsDialog) {
        ProStrengthToolsDialog(
            sessions = sessions,
            prefs = prefs,
            onDismiss = { showProToolsDialog = false }
        )
    }

    if (showFocusOverlay && activeWorkout.isActive) {
        ActiveWorkoutFocusOverlay(
            state = activeWorkout,
            prefs = prefs,
            onToggleComplete = { exId, setId ->
                onVibrateTap()
                viewModel.toggleSetCompleted(exId, setId, prefs.defaultRestSeconds)
            },
            onExitFocus = { showFocusOverlay = false }
        )
    }

    if (showGymTimerSheet) {
        DisposableEffect(Unit) {
            onTimerSheetVisibilityChanged(true)
            onDispose { onTimerSheetVisibilityChanged(false) }
        }
        ModalBottomSheet(
            onDismissRequest = { showGymTimerSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            GymTimerPanelSheetContent(
                restTimer = restState.value,
                stopwatch = clockState.value,
                defaultRestSeconds = prefs.defaultRestSeconds,
                vibrationEnabled = prefs.restVibrationEnabled,
                voiceCuesEnabled = prefs.voiceCuesEnabled,
                initialMode = gymTimerInitialMode,
                onStartRest = { sec ->
                    onVibrateTap()
                    viewModel.startRestTimer(sec)
                },
                onTogglePauseRest = {
                    onVibrateTap()
                    viewModel.togglePauseRestTimer()
                },
                onAdjustRest = { delta ->
                    onVibrateTap()
                    viewModel.adjustRestTimer(delta)
                },
                onStopRest = {
                    onVibrateTap()
                    viewModel.stopRestTimer()
                },
                onToggleStopwatch = {
                    onVibrateTap()
                    viewModel.toggleStopwatch()
                },
                onLapStopwatch = {
                    onVibrateTap()
                    viewModel.recordStopwatchLap()
                },
                onResetStopwatch = {
                    onVibrateTap()
                    viewModel.resetStopwatch()
                },
                onSelectStopwatchAlertInterval = { sec ->
                    onVibrateTap()
                    viewModel.setStopwatchAlertInterval(sec)
                },
                onToggleVibration = onToggleRestVibration,
                onToggleVoiceCues = onToggleVoiceCues
            )
        }
    }

    if (showLogCardioDialog) {
        LogCardioDialog(
            distanceUnit = prefs.distanceUnit,
            onDismiss = { showLogCardioDialog = false },
            onSave = { type, duration, distKm, kcal, hr, notes ->
                viewModel.logCardio(type, duration, distKm, kcal, hr, notes)
                showLogCardioDialog = false
            }
        )
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(stringResource(R.string.ui_discard_active_workout)) },
            text = { Text(stringResource(R.string.ui_your_logged_sets_in_this_session_will_not_be)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardConfirm = false
                        viewModel.discardWorkout()
                    }
                ) {
                    Text(stringResource(R.string.ui_discard), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text(stringResource(R.string.ui_keep_training))
                }
            }
        )
    }

    if (showUncheckedFinishPrompt) {
        val uncheckedCount = activeWorkout.exercises.sumOf { ex ->
            ex.sets.count { set -> !set.completed && (set.reps.toIntOrNull() ?: 0) > 0 }
        }
        val checkedCount = activeWorkout.exercises.sumOf { ex ->
            ex.sets.count { set -> set.completed && (set.reps.toIntOrNull() ?: 0) > 0 }
        }
        AlertDialog(
            onDismissRequest = { showUncheckedFinishPrompt = false },
            modifier = Modifier.testTag("unchecked_sets_finish_dialog"),
            title = { Text(stringResource(R.string.ui_finish_with_unchecked_sets)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (checkedCount > 0) {
                            pluralStringResource(R.plurals.feature_unchecked_sets, uncheckedCount, uncheckedCount, checkedCount)
                        } else {
                            stringResource(R.string.feature_finish_without_checks, uncheckedCount)
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                showUncheckedFinishPrompt = false
                                viewModel.finishAndSaveWorkout(prefs.weightUnit, includeUncheckedSets = true)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("finish_complete_all_sets_btn"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.ui_complete_all_finish))
                        }
                        if (checkedCount > 0) {
                            FilledTonalButton(
                                onClick = {
                                    showUncheckedFinishPrompt = false
                                    viewModel.finishAndSaveWorkout(prefs.weightUnit, includeUncheckedSets = false)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("finish_skip_unchecked_sets_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(stringResource(R.string.feature_finish_checked, checkedCount))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showUncheckedFinishPrompt = false },
                    modifier = Modifier.testTag("finish_cancel_return_btn")
                ) {
                    Text(stringResource(R.string.ui_keep_training))
                }
            }
        )
    }

    if (activeWorkout.isActive && activeWorkout.hasAmbiguousLegacyUnit) {
        AlertDialog(
            onDismissRequest = { viewModel.resolveLegacyDraftUnit(prefs.weightUnit) },
            modifier = Modifier.testTag("legacy_draft_unit_dialog"),
            title = { Text(stringResource(R.string.ui_confirm_recovered_workout_units)) },
            text = {
                Text(
                    stringResource(R.string.ui_this_workout_draft_was_saved_before_unit_metadata_was),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.resolveLegacyDraftUnit(WeightUnit.KG) },
                    modifier = Modifier.testTag("legacy_unit_confirm_kg")
                ) {
                    Text(stringResource(R.string.ui_kilograms_kg))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.resolveLegacyDraftUnit(WeightUnit.LB) },
                    modifier = Modifier.testTag("legacy_unit_confirm_lb")
                ) {
                    Text(stringResource(R.string.ui_pounds_lb))
                }
            }
        )
    }

    durationAnomalyPrompt?.let { prompt ->
        var editedMinutes by remember(prompt) { mutableStateOf(prompt.suggestedMinutes.toString()) }
        val parsedMinutes = editedMinutes.toIntOrNull()?.coerceIn(1, 720)
        AlertDialog(
            onDismissRequest = viewModel::dismissDurationAnomaly,
            modifier = Modifier.testTag("duration_anomaly_dialog"),
            title = { Text(stringResource(R.string.ui_verify_workout_duration)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = prompt.message,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = editedMinutes,
                        onValueChange = { editedMinutes = it.filter(Char::isDigit).take(3) },
                        label = { Text(stringResource(R.string.ui_workout_duration_minutes)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("duration_anomaly_minutes_input"),
                        shape = RoundedCornerShape(12.dp)
                    )
                    if (prompt.reason == DurationAnomalyReason.UNUSUALLY_LONG) {
                        OutlinedButton(
                            onClick = { viewModel.confirmDurationAnomalyAndSave(prompt.detectedMinutes) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("duration_anomaly_keep_detected_btn"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.feature_duration_keep, WorkoutDraftMath.formatDurationLabel(prompt.detectedMinutes)))
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.confirmDurationAnomalyAndSave(parsedMinutes ?: prompt.suggestedMinutes)
                    },
                    enabled = parsedMinutes != null,
                    modifier = Modifier.testTag("duration_anomaly_save_corrected_btn")
                ) {
                    Text(stringResource(R.string.feature_duration_save, parsedMinutes ?: prompt.suggestedMinutes))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissDurationAnomaly,
                    modifier = Modifier.testTag("duration_anomaly_cancel_btn")
                ) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    sessionToDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { sessionToDelete = null },
            title = { Text(stringResource(R.string.ui_delete_workout_log)) },
            text = { Text(stringResource(R.string.feature_remove_from_history, item.session.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSession(item.session.id)
                        sessionToDelete = null
                    }
                ) {
                    Text(stringResource(R.string.ui_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionToDelete = null }) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }
}

@Composable
private fun WorkoutsSubTab(
    sessions: List<WorkoutSessionWithSets>,
    history: Boolean,
    header: @Composable () -> Unit,
    cardioCount: Int,
    prefs: UserPreferences,
    restState: State<RestTimerState>,
    clockState: State<StopwatchState>,
    onOpenTimerSheet: (Int) -> Unit,
    onViewPlans: () -> Unit,
    onStartWorkout: (String) -> Unit,
    onCloneSession: (WorkoutSessionWithSets) -> Unit,
    onEditSession: (WorkoutSessionWithSets) -> Unit,
    onShareSession: (WorkoutSessionWithSets) -> Unit,
    onDeleteSession: (WorkoutSessionWithSets) -> Unit,
    onInspectExercise: (String, String) -> Unit,
    onJumpToCardio: () -> Unit,
    onOpenMobility: () -> Unit = {}
) {
    var expandedFocus by rememberSaveable { mutableStateOf(false) }
    val totalVolumeKg = remember(sessions) { sessions.sumOf { it.session.totalVolumeKg } }
    val totalSets = remember(sessions) { sessions.sumOf { it.sets.size } }

    val bannerVisible by remember(restState, clockState) {
        derivedStateOf { restState.value.isActive || clockState.value.isRunning || clockState.value.elapsedMs > 0L }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("workouts_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (bannerVisible) {
            item(key = "running_timer") {
                RunningTimerMiniBanner(
                    restTimer = restState.value,
                    stopwatch = clockState.value,
                    onClick = onOpenTimerSheet
                )
            }
        }

        if (!history) item(key = "planned_session") { header() }
        if (history && sessions.isNotEmpty()) item(key = "watch_comparison") { CompareWatch(sessions) }
        if (history && sessions.isNotEmpty()) item {
            Card(
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column {
                    Text(stringResource(R.string.ui_progressive_overload_hub),
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp),
                        style = MaterialTheme.typography.titleMedium)
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            MetricMiniPill(
                                label = stringResource(R.string.tracking_sessions),
                                value = (sessions.size + cardioCount).toString(),
                                accent = PlasmaMagenta,
                                modifier = Modifier.weight(1f)
                            )
                            MetricMiniPill(
                                label = stringResource(R.string.tracking_sets),
                                value = totalSets.toString(),
                                accent = ProteinEmerald,
                                modifier = Modifier.weight(1f)
                            )
                            MetricMiniPill(
                                label = stringResource(R.string.tracking_volume),
                                value = UnitFormatters.formatVolume(totalVolumeKg, prefs.weightUnit),
                                accent = PlasmaIce,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (history) {
                            TextButton(onClick = { onStartWorkout("Strength Session") }) { Text(stringResource(R.string.ux_start_empty)) }
                        }
                    }
                }
            }
        }

        if (!history) item {
            
            Column {
                TextButton({ expandedFocus = !expandedFocus }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.ux_more_training)) }
                if (expandedFocus) {
                            val aiController = LocalAiHubController.current
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = aiController.onOpenWorkoutLogger,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("train_ai_quick_log_button"),
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.ui_ai_log_lift), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                FilledTonalButton(
                                    onClick = aiController.onOpenSplitArchitect,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("train_ai_split_builder_button"),
                                    shape = RoundedCornerShape(16.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp)
                                ) {
                                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.ui_ai_split_plan), maxLines = 1, overflow = TextOverflow.Ellipsis)
                } 
            }
        }
            }
        }
        if (!history && expandedFocus) item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.ui_training_focus),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.ui_swipe_to_explore),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        EditorialImageHeroCard(
                            imageRes = R.drawable.img_hero_plasma_strength_1797720730739,
                            badge = stringResource(R.string.tracking_hypertrophy_badge),
                            title = stringResource(R.string.tracking_strength_title),
                            subtitle = stringResource(R.string.tracking_strength_description),
                            accentColor = PlasmaMagenta,
                            height = 148.dp,
                            onClick = { onStartWorkout("Strength & Hypertrophy") },
                            modifier = Modifier.width(276.dp)
                        )
                    }
                    item {
                        EditorialImageHeroCard(
                            imageRes = R.drawable.img_hero_plasma_hiit_1797720731561,
                            badge = stringResource(R.string.tracking_conditioning_badge),
                            title = stringResource(R.string.tracking_conditioning_title),
                            subtitle = stringResource(R.string.tracking_conditioning_description),
                            accentColor = PlasmaIce,
                            height = 148.dp,
                            onClick = onJumpToCardio,
                            modifier = Modifier.width(276.dp)
                        )
                    }
                    item {
                        EditorialImageHeroCard(
                            imageRes = R.drawable.img_hero_plasma_recovery_1797720732537,
                            badge = stringResource(R.string.tracking_recovery_badge),
                            title = stringResource(R.string.tracking_recovery_title),
                            subtitle = stringResource(R.string.tracking_recovery_description),
                            accentColor = HydrationSky,
                            height = 148.dp,
                            onClick = onOpenMobility,
                            modifier = Modifier.width(276.dp)
                        )
                    }
                }
            }
        }

        if (history) item {
            Text(
                text = stringResource(R.string.ui_recent_strength_workouts),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (history && sessions.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.FitnessCenter,
                                contentDescription = stringResource(R.string.a11y_no_workouts_yet),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Text(stringResource(R.string.ui_no_workouts_logged_yet), style = MaterialTheme.typography.titleMedium)
                        Button({ onStartWorkout("Strength Session") }) { Text(stringResource(R.string.ux_start_first)) }
                        TextButton(onViewPlans) { Text(stringResource(R.string.ux_view_plans)) }
                    }
                }
            }
        } else if (history) {
            items(sessions, key = { it.session.id }) { item ->
                WorkoutHistoryCard(
                    item = item,
                    prefs = prefs,
                    onCloneClick = { onCloneSession(item) },
                    onEditClick = { onEditSession(item) },
                    onShareClick = { onShareSession(item) },
                    onDeleteClick = { onDeleteSession(item) },
                    onInspectExercise = onInspectExercise
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ProgramsAndLibrarySubTab(
    savedRoutines: List<app.rynpace.github.data.local.WorkoutRoutineEntity>,
    customExercises: List<CustomExerciseEntity>,
    onRename: (Long, String) -> Unit,
    avatarGender: AvatarGender,
    onSelectAvatarGender: (AvatarGender) -> Unit,
    selectedMuscleFilter: String,
    onSelectMuscleFilter: (String) -> Unit,
    onStartRoutine: (String, List<app.rynpace.github.data.RoutineExerciseSpec>) -> Unit,
    onDeleteRoutine: (Long) -> Unit,
    onOpenCreateCustomExercise: () -> Unit,
    onDeleteCustomExercise: (Long) -> Unit,
    onOpenExerciseGuide: (String, String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val richCatalog = remember(context) {
        app.rynpace.github.data.workout.Exercise3DCatalogStore.getAll(context)
    }
    val richByName = remember(richCatalog) {
        richCatalog.associateBy { it.name.lowercase() }
    }
    val muscleFilters = remember(richCatalog) {
        if (richCatalog.isNotEmpty()) {
            app.rynpace.github.data.workout.Exercise3DCatalogStore.muscleGroupFilters()
        } else {
            listOf("All") + CoreMetricDomain.muscleGroupsTracked
        }
    }
    val equipmentFilters = remember {
        app.rynpace.github.data.workout.Exercise3DCatalogStore.equipmentFilters()
    }
    var selectedEquipmentFilter by rememberSaveable { mutableStateOf("All") }
    var query by rememberSaveable { mutableStateOf("") }
    var renameId by rememberSaveable { mutableStateOf<Long?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    val filteredCustom = remember(customExercises, selectedMuscleFilter, selectedEquipmentFilter, query) {
        customExercises.filter {
            (selectedMuscleFilter == "All" || it.muscleGroup.equals(selectedMuscleFilter, true)) &&
                (selectedEquipmentFilter == "All" || it.equipment.equals(selectedEquipmentFilter, true)) &&
                it.name.contains(query.trim(), true)
        }
    }
    val filteredExercises = remember(selectedMuscleFilter, selectedEquipmentFilter, query, richCatalog) {
        if (richCatalog.isNotEmpty()) {
            app.rynpace.github.data.workout.Exercise3DCatalogStore.search(
                context = context,
                query = query,
                muscleGroup = selectedMuscleFilter,
                equipment = selectedEquipmentFilter,
            ).map { it.toTemplate() }
        } else {
            guideExercises.filter {
                (selectedMuscleFilter == "All" || it.muscleGroup.equals(selectedMuscleFilter, true)) &&
                    (it.name.contains(query.trim(), true) || it.muscleGroup.contains(query.trim(), true))
            }
        }
    }
    renameId?.let { id ->
        AlertDialog(onDismissRequest = { renameId = null }, title = { Text(stringResource(R.string.tr_rename)) },
            text = { OutlinedTextField(name, { name = it.take(100) }, Modifier.testTag("rename_input"), singleLine = true) },
            confirmButton = {
                TextButton(onClick = { onRename(id, name); renameId = null }, enabled = name.isNotBlank()) {
                    Text(stringResource(R.string.tr_save))
                }
            }, dismissButton = { TextButton(onClick = { renameId = null }) { Text(stringResource(R.string.tr_cancel)) } })
    }

    var routines by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!routines, { routines = false }, { Text(stringResource(R.string.ux_exercises)) })
                FilterChip(routines, { routines = true }, { Text(stringResource(R.string.ux_routines)) }, Modifier.testTag("library_routines"))
            }
        }
        if (!routines) {
        item {
            OutlinedTextField(query, { query = it },
                Modifier.fillMaxWidth().testTag("train_library_search"), singleLine = true,
                label = { Text(stringResource(R.string.tr_find)) })
        }
        item {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.ui_exercise_form_muscle_library),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = stringResource(R.string.tr_library_count, filteredExercises.size + filteredCustom.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = onOpenCreateCustomExercise,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("create_custom_exercise_library_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.ui_custom))
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(muscleFilters) { group ->
                        FilterChip(
                            selected = selectedMuscleFilter == group,
                            onClick = { onSelectMuscleFilter(group) },
                            label = { Text(categoryLabel(group)) }
                        )
                    }
                }
                if (richCatalog.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(equipmentFilters) { eq ->
                            FilterChip(
                                selected = selectedEquipmentFilter == eq,
                                onClick = { selectedEquipmentFilter = eq },
                                label = { Text(categoryLabel(eq)) }
                            )
                        }
                    }
                }
            }
        }

        } else {
            if (savedRoutines.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.ui_your_saved_routines),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(savedRoutines, key = { "saved_${it.id}" }) { routine ->
                    TextButton(onClick = { renameId = routine.id; name = routine.name },
                        modifier = Modifier.testTag("rename_routine_${routine.id}")) {
                        Text(stringResource(R.string.tr_name_edit, routine.name))
                    }
                    val specs = remember(routine.exercisesSpec) { CoreMetricDomain.decodeRoutineSpec(routine.exercisesSpec) }
                    RoutineCardItem(
                        name = routine.name,
                        splitTag = routine.splitTag,
                        exercises = specs,
                        onStart = { onStartRoutine(routine.name, specs) },
                        onDelete = confirmRemoval(routine.id, stringResource(R.string.tracking_routine, routine.name), stringResource(R.string.tracking_keep_workouts)) { onDeleteRoutine(routine.id) }
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.ui_built_in_training_splits),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = stringResource(R.string.ui_auto_fills_your_last_weights_and_progressive_overload_targets),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            items(CoreMetricDomain.builtInRoutines, key = { it.name }) { preset ->
                RoutineCardItem(
                    name = preset.name,
                    splitTag = preset.splitTag,
                    exercises = preset.exercises,
                    onStart = { onStartRoutine(preset.name, preset.exercises) },
                    onDelete = null
                )
            }

        }
        if (!routines) {
        if (filteredCustom.isEmpty() && filteredExercises.isEmpty()) item { Text(stringResource(R.string.tr_zero)) }
        if (filteredCustom.isNotEmpty()) {
            items(filteredCustom, key = { "custom_ex_${it.id}" }) { custom ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenExerciseGuide(custom.name, custom.muscleGroup) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(custom.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text(
                                text = if (custom.notes.isNotBlank()) {
                                    stringResource(R.string.feature_custom_notes, categoryLabel(custom.muscleGroup), categoryLabel(custom.equipment), custom.notes)
                                } else stringResource(R.string.feature_custom_exercise, categoryLabel(custom.muscleGroup), categoryLabel(custom.equipment)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = confirmRemoval(custom.id, stringResource(R.string.tracking_custom_exercise, custom.name), stringResource(R.string.tracking_keep_sets)) { onDeleteCustomExercise(custom.id) }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = stringResource(R.string.a11y_delete_custom_exercise, custom.name),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        items(filteredExercises, key = { "lib_${it.name}" }) { template ->
            val rich = richByName[template.name.lowercase()]
            val meta = remember(template.name, rich) {
                if (rich == null) ExerciseGuideCatalog.resolve(template.name, template.muscleGroup) else null
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenExerciseGuide(template.name, template.muscleGroup) }
                    .testTag("exercise_guide_${template.name.lowercase().replace(" ", "_")}"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Exercise3DBadgeThumbnail(
                        muscleGroup = rich?.muscleGroup ?: template.muscleGroup,
                        bundledOffline = rich?.bundledOffline ?: true,
                        modifier = Modifier.size(48.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = template.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        val resources = androidx.compose.ui.platform.LocalResources.current
                        Text(
                            text = if (rich != null) {
                                stringResource(
                                    R.string.tr_3d_exercise_meta,
                                    rich.primaryMuscle,
                                    rich.equipment,
                                    rich.difficulty
                                )
                            } else {
                                val resolved = meta!!
                                val muscleSummary = resolved.primaryZones.joinToString(", ") { resources.categoryLabel(it.label) }
                                    .ifBlank { resources.categoryLabel(template.muscleGroup.ifBlank { "Custom" }) }
                                if (resolved.hasVerifiedVisualGuide) {
                                    stringResource(R.string.feature_guide_muscle, muscleSummary, categoryLabel(resolved.equipment))
                                } else {
                                    stringResource(R.string.feature_guide_missing, muscleSummary)
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = categoryLabel(template.muscleGroup),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun CardioAndHiitSubTab(
    cardioSessions: List<CardioSessionEntity>,
    prefs: UserPreferences,
    intervalTimerState: State<IntervalTimerState>,
    outdoorCardioState: State<OutdoorCardioState>,
    onOpenLogCardio: () -> Unit,
    onSelectOutdoorActivity: (String) -> Unit,
    onAddOutdoorDistance: (Double) -> Unit,
    onRecordOutdoorSplit: (Double) -> Unit,
    onToggleOutdoorTimer: () -> Unit,
    onSaveOutdoorSession: () -> Unit,
    onResetOutdoorSession: () -> Unit,
    onSelectIntervalPreset: (String, Int, Int, Int) -> Unit,
    onToggleIntervalTimer: () -> Unit,
    onResetIntervalTimer: () -> Unit,
    onSaveIntervalSession: () -> Unit,
    onDeleteCardio: (Long) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "cardio_log_cta") {
            Button(onClick = onOpenLogCardio, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .testTag("open_log_cardio_button")) { Text(stringResource(R.string.ux_cardio_done)) }
        }
        item(key = "cardio_live_outdoor") {
            Text(stringResource(R.string.tr_no_gps), modifier = Modifier.padding(bottom = 8.dp))
            LiveOutdoorCardioCard(
                state = outdoorCardioState.value,
                distanceUnit = prefs.distanceUnit,
                onSelectActivity = onSelectOutdoorActivity,
                onAddDistance = onAddOutdoorDistance,
                onRecordUnitSplit = onRecordOutdoorSplit,
                onToggleStartPause = onToggleOutdoorTimer,
                onSaveSession = onSaveOutdoorSession,
                onReset = onResetOutdoorSession
            )
        }

        item(key = "cardio_live_intervals") {
            var showIntervals by rememberSaveable { mutableStateOf(false) }
            val currentInterval = intervalTimerState.value
            TextButton({ showIntervals = !showIntervals }) { Text(stringResource(R.string.ux_intervals)) }
            if (showIntervals || currentInterval.hasSessionProgress)
            IntervalTimerCard(
                state = currentInterval,
                onSelectPreset = onSelectIntervalPreset,
                onToggleStartPause = onToggleIntervalTimer,
                onReset = onResetIntervalTimer,
                onSaveSession = onSaveIntervalSession
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.ui_cardio_hiit_history),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }

        if (cardioSessions.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = stringResource(R.string.ui_use_the_interval_timer_above_or_tap_log_cardio),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(cardioSessions, key = { "cardio_${it.id}" }) { cardio ->
                CardioHistoryCard(
                    item = cardio,
                    prefs = prefs,
                    onDelete = confirmRemoval(cardio.id, "${cardio.activityType} · ${cardio.dateKey}") { onDeleteCardio(cardio.id) }
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ActiveWorkoutView(
    viewWeek: () -> Unit,
    onSimpleModeChange: (Boolean) -> Unit,
    onPauseWorkout: () -> Unit = {},
    onResumeWorkout: () -> Unit = {},
    onOpenFocusView: () -> Unit = {},
    state: ActiveWorkoutState,
    prefs: UserPreferences,
    activeInjuries: List<InjuryPainLogEntity>,
    restState: State<RestTimerState>,
    clockState: State<StopwatchState>,
    onTitleChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onEditingDurationChange: (Int) -> Unit = {},
    onQuickLogShorthand: (String) -> Unit,
    onAddExerciseClick: () -> Unit,
    onPlateCalcClick: () -> Unit,
    onSaveAsRoutineClick: () -> Unit,
    onShowExerciseGuide: (String, String) -> Unit,
    onSwapExercise: (Long, String, String) -> Unit,
    onRemoveExercise: (Long) -> Unit,
    onCycleSuperset: (Long) -> Unit,
    onApplyOverload: (Long) -> Unit,
    onGenerateWarmups: (Long) -> Unit,
    onAddSet: (Long) -> Unit,
    onUpdateSet: (Long, Long, String?, String?) -> Unit,
    onCycleSetType: (Long, Long) -> Unit,
    onOpenSetTypePicker: (Long, Long, String) -> Unit = { _, _, _ -> },
    onUpdateSetRpe: (Long, Long, String) -> Unit,
    onToggleComplete: (Long, Long) -> Unit,
    onRemoveSet: (Long, Long) -> Unit,
    onStartRest: (Int) -> Unit,
    onTogglePauseRest: () -> Unit,
    onAdjustRest: (Int) -> Unit,
    onStopRest: () -> Unit,
    onToggleStopwatch: () -> Unit,
    onOpenFullTimerSheet: (Int) -> Unit,
    onDiscardClick: () -> Unit,
    onSaveClick: () -> Unit
) {
    var quickShorthandText by remember { mutableStateOf("") }
    var options by rememberSaveable(state.sessionUuid) { mutableStateOf(false) }
    val editorList = rememberLazyListState()
    val extendedColors = RynpaceTheme.colors
    var elapsedSeconds by remember(state.sessionUuid) { mutableIntStateOf(0) }
    LaunchedEffect(
        state.isActive,
        state.isPaused,
        state.accumulatedActiveMs,
        state.activeSegmentRealtimeMs,
        state.editingSessionId
    ) {
        if (state.editingSessionId != null) return@LaunchedEffect
        fun computeSeconds(): Int {
            val liveDeltaMs = if (!state.isPaused && state.activeSegmentRealtimeMs != null) {
                (SystemClock.elapsedRealtime() - state.activeSegmentRealtimeMs).coerceAtLeast(0L)
            } else {
                0L
            }
            return ((state.accumulatedActiveMs + liveDeltaMs) / 1000L).toInt()
        }
        elapsedSeconds = computeSeconds()
        while (state.isActive && !state.isPaused && state.activeSegmentRealtimeMs != null) {
            delay(1000L)
            elapsedSeconds = computeSeconds()
        }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .imePadding()
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.editingSessionId == null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = DateUtils.formatElapsedTime(elapsedSeconds.toLong()),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = TelemetryMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = if (state.isPaused) extendedColors.carbsInk else extendedColors.proteinInk,
                                    modifier = Modifier.testTag("active_workout_elapsed_timer")
                                )
                                if (state.isPaused) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = extendedColors.carbsInk.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.tr_paused_badge),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = extendedColors.carbsInk,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (state.editingSessionId == null) {
                        IconButton(
                            onClick = { if (state.isPaused) onResumeWorkout() else onPauseWorkout() },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("pause_resume_workout_button")
                        ) {
                            Icon(
                                imageVector = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = stringResource(
                                    if (state.isPaused) R.string.tr_resume_workout else R.string.tr_pause_workout
                                ),
                                tint = if (state.isPaused) extendedColors.proteinInk else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (state.exercises.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = onOpenFocusView,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("open_focus_view_button")
                        ) {
                            Text(
                                text = stringResource(R.string.tr_focus_view_cta),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                    ActiveRestTimerIconButton(
                        restState = restState,
                        onOpenFullTimerSheet = { onOpenFullTimerSheet(0) }
                    )
                }
            if (state.exercises.isEmpty()) {
                Button(onClick = onAddExerciseClick, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    .testTag("add_exercise_button")) { Text(stringResource(R.string.ux_first_exercise)) }
                Text(stringResource(R.string.ux_session_hint), style = MaterialTheme.typography.bodySmall)
            }
            Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = onDiscardClick,
                        modifier = Modifier.testTag("discard_workout_button")
                    ) {
                        Text(stringResource(R.string.ui_discard), color = MaterialTheme.colorScheme.error)
                    }
                TextButton({
                        // Opening inserts rows before the currently visible, keyed exercise.
                        // Override LazyColumn's default of anchoring that exercise at the top.
                        if (!options) editorList.requestScrollToItem(0)
                        options = !options
                    }, Modifier.weight(1f).testTag("session_options")) {
                        Text(stringResource(if (options) R.string.ux_hide_options else R.string.ux_workout_options))
                }
                    Button(
                        onClick = onSaveClick,
                    enabled = state.exercises.isNotEmpty(),
                        modifier = Modifier.testTag("finish_workout_button"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(stringResource(R.string.save_workout))
                    }
                }

                // Built-in Rest Timer & Gym Stopwatch Bar (scoped so 1s ticks never recompose the editor or set inputs)
                ScopedDockedTimerSlot(
                    restState = restState,
                    clockState = clockState,
                    showWhenActive = true,
                    defaultRestSeconds = prefs.defaultRestSeconds,
                    vibrationEnabled = prefs.restVibrationEnabled,
                    onStartRest = onStartRest,
                    onTogglePauseRest = onTogglePauseRest,
                    onAdjustRest = onAdjustRest,
                    onStopRest = onStopRest,
                    onToggleStopwatch = onToggleStopwatch,
                    onOpenFullTimerSheet = onOpenFullTimerSheet
                )
            }
        }

        LazyColumn(
        state = editorList,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        if (options) {
                item(key = "session_view_week") {
                    TextButton(viewWeek, Modifier.testTag("session_view_week")) { Text(stringResource(R.string.ux_week_review)) }
                }
        item(key = "session_options_panel") {
            Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onPlateCalcClick) {
                            Icon(
                                imageVector = Icons.Default.Calculate,
                                contentDescription = stringResource(R.string.a11y_plate_calculator),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onSaveAsRoutineClick) {
                            Icon(
                                imageVector = Icons.Default.BookmarkAdd,
                                contentDescription = stringResource(R.string.a11y_save_as_reusable_routine),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                ScopedDockedTimerSlot(
                    restState = restState,
                    clockState = clockState,
                    showWhenActive = false,
                    defaultRestSeconds = prefs.defaultRestSeconds,
                    vibrationEnabled = prefs.restVibrationEnabled,
                    onStartRest = onStartRest,
                    onTogglePauseRest = onTogglePauseRest,
                    onAdjustRest = onAdjustRest,
                    onStopRest = onStopRest,
                    onToggleStopwatch = onToggleStopwatch,
                    onOpenFullTimerSheet = onOpenFullTimerSheet
                )
                OutlinedTextField(
                    value = state.title,
                    onValueChange = onTitleChange,
                    label = { Text(stringResource(R.string.ui_workout_name)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("workout_title_input"),
                    shape = RoundedCornerShape(14.dp)
                )
            }
        }

            if (!prefs.quietWorkoutMode) item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = quickShorthandText,
                            onValueChange = { quickShorthandText = it },
                            placeholder = {
                                Text(
                                    stringResource(R.string.ui_quick_set_e_g_bench_185x6_rpe8),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Bolt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_shorthand_set_input"),
                            shape = RoundedCornerShape(12.dp)
                        )
                        FilledTonalButton(
                            onClick = {
                                if (quickShorthandText.isNotBlank()) {
                                    onQuickLogShorthand(quickShorthandText)
                                    quickShorthandText = ""
                                }
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("quick_shorthand_set_submit"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) {
                            Text(stringResource(R.string.ui_log))
                        }
                    }
                }
            }
        }

            items(state.exercises, key = { it.localId }) { exercise ->
                val supersetPartners = remember(state.exercises, exercise.supersetGroup, exercise.localId) {
                    val grp = exercise.supersetGroup ?: return@remember emptyList<String>()
                    state.exercises
                        .filter { it.supersetGroup == grp && it.localId != exercise.localId }
                        .map { it.name }
                }
                val painSwap = remember(exercise.name, exercise.muscleGroup, activeInjuries) {
                    UnifiedFitnessIntelligence.findPainSwapForExercise(
                        exerciseName = exercise.name,
                        muscleGroup = exercise.muscleGroup,
                        activeInjuries = activeInjuries
                    )
                }
                ActiveExerciseCard(
                    simple = prefs.simpleSetEntry,
                    onSimpleModeChange = onSimpleModeChange,
                    exercise = exercise,
                    supersetPartners = supersetPartners,
                    painSwap = painSwap,
                    weightUnitLabel = prefs.weightUnit.label.uppercase(Locale.US),
                    showCoachingHints = prefs.coachingPromptsEnabled && !prefs.quietWorkoutMode,
                    onShowGuide = { onShowExerciseGuide(exercise.name, exercise.muscleGroup) },
                    onSwapExercise = { altName, altMuscle -> onSwapExercise(exercise.localId, altName, altMuscle) },
                    onCycleSuperset = { onCycleSuperset(exercise.localId) },
                    onApplyOverload = { onApplyOverload(exercise.localId) },
                    onGenerateWarmups = { onGenerateWarmups(exercise.localId) },
                    onRemoveExercise = { onRemoveExercise(exercise.localId) },
                    onAddSet = { onAddSet(exercise.localId) },
                    onUpdateSet = { setId, weightVal, reps -> onUpdateSet(exercise.localId, setId, weightVal, reps) },
                    onCycleSetType = { setId -> onCycleSetType(exercise.localId, setId) },
                    onOpenSetTypePicker = { setId ->
                        val currentType = exercise.sets.firstOrNull { it.localId == setId }?.setType.orEmpty()
                        onOpenSetTypePicker(exercise.localId, setId, currentType)
                    },
                    onUpdateSetRpe = { setId, rpe -> onUpdateSetRpe(exercise.localId, setId, rpe) },
                    onToggleComplete = { setId -> onToggleComplete(exercise.localId, setId) },
                    onRemoveSet = { setId -> onRemoveSet(exercise.localId, setId) }
                )
            }

        if (state.exercises.isNotEmpty()) item {
                OutlinedButton(
                    onClick = onAddExerciseClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("add_exercise_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.add_exercise), style = MaterialTheme.typography.titleSmall)
                }
            }

            if (state.editingSessionId != null) {
                item {
                    var durationText by remember(state.editingSessionId, state.editingDurationMinutes) {
                        mutableStateOf((state.editingDurationMinutes ?: 30).toString())
                    }
                    OutlinedTextField(
                        value = durationText,
                        onValueChange = { raw ->
                            val clean = raw.filter { it.isDigit() }.take(4)
                            durationText = clean
                            clean.toIntOrNull()?.takeIf { it in 1..1440 }?.let(onEditingDurationChange)
                        },
                        label = { Text(stringResource(R.string.ui_workout_duration_min)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_workout_duration_input"),
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = state.notes,
                    onValueChange = onNotesChange,
                    label = { Text(stringResource(R.string.ui_session_notes_optional)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
            }
        }
    }
}

@Composable
private fun MetricMiniPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 11.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = TelemetryMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ActiveRestTimerIconButton(
    restState: State<RestTimerState>,
    onOpenFullTimerSheet: () -> Unit
) {
    val isActive by remember(restState) { derivedStateOf { restState.value.isActive } }
    IconButton(
        onClick = onOpenFullTimerSheet,
        modifier = Modifier
            .size(48.dp)
            .testTag("active_workout_rest_timer_button")
    ) {
        Icon(
            imageVector = Icons.Default.Timer,
            contentDescription = stringResource(R.string.tr_rest_timer),
            tint = if (isActive) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ScopedDockedTimerSlot(
    restState: State<RestTimerState>,
    clockState: State<StopwatchState>,
    showWhenActive: Boolean,
    defaultRestSeconds: Int,
    vibrationEnabled: Boolean,
    onStartRest: (Int) -> Unit,
    onTogglePauseRest: () -> Unit,
    onAdjustRest: (Int) -> Unit,
    onStopRest: () -> Unit,
    onToggleStopwatch: () -> Unit,
    onOpenFullTimerSheet: (Int) -> Unit
) {
    val isTimerRunning by remember(restState, clockState) {
        derivedStateOf { restState.value.isActive || clockState.value.isRunning }
    }
    if (isTimerRunning != showWhenActive) return
    Box {
        GymTimerDockedBar(
            restTimer = restState.value,
            stopwatch = clockState.value,
            defaultRestSeconds = defaultRestSeconds,
            vibrationEnabled = vibrationEnabled,
            onStartRest = onStartRest,
            onTogglePauseRest = onTogglePauseRest,
            onAdjustRest = onAdjustRest,
            onStopRest = onStopRest,
            onToggleStopwatch = onToggleStopwatch,
            onOpenFullTimerSheet = onOpenFullTimerSheet
        )
    }
}

