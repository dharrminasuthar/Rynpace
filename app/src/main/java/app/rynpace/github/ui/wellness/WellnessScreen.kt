package app.rynpace.github.ui.wellness

import app.rynpace.github.ui.categoryLabel
import androidx.compose.ui.res.pluralStringResource
import app.rynpace.github.ui.confirmRemoval
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import app.rynpace.github.ui.theme.SleepViolet
import app.rynpace.github.ui.components.BoundedDrawableImage
import app.rynpace.github.ui.theme.PlasmaMagentaFill
import app.rynpace.github.ui.theme.PlasmaMagentaBright
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.MobilityRoutine
import app.rynpace.github.data.MuscleRecoveryStatus
import app.rynpace.github.data.platform.ShareCardGenerator
import app.rynpace.github.data.platform.WeeklyShareReport
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.ui.components.AiCoachNudgePill
import app.rynpace.github.ui.components.AnimatedActivityRing
import app.rynpace.github.ui.components.CoreMetricScreenHeader
import app.rynpace.github.ui.components.LocalAiHubController
import app.rynpace.github.ui.components.ObsidianHeroCard
import app.rynpace.github.ui.components.SegmentedSubTabBar
import app.rynpace.github.ui.components.WeeklyCalendarStrip
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.PlasmaIce
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import kotlinx.coroutines.launch
import app.rynpace.github.ui.workout.MuscleRecoveryHeatmapCard
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import app.rynpace.github.R
import app.rynpace.github.ui.components.FeaturePermissionAction
import app.rynpace.github.ui.components.PermissionPromptHelper
import java.util.Locale

import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WellnessScreen(
    viewModel: WellnessViewModel,
    muscleRecovery: List<MuscleRecoveryStatus>,
    prefs: UserPreferences,
    onOpenSettings: () -> Unit,
    onJumpToTrain: () -> Unit,
    onJumpToFuel: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    activeTrainingTitle: String? = null,
    onLogMeal: () -> Unit = onJumpToFuel,
    onOpenDiaryDay: (String) -> Unit = { onJumpToFuel() },
    aiWeeklyReviewText: String? = null,
    isAnalyzingWeeklyAi: Boolean = false,
    aiWeeklyError: String? = null,
    onRunWeeklyAiReview: () -> Unit = {},
    onActivateStreakPause: (reason: String, untilDateKey: String) -> Unit = { _, _ -> },
    onClearStreakPause: () -> Unit = {},
    onEnableCycleMode: () -> Unit = {},
    onUpdateTodayCardLayout: (orderCsv: String, hiddenCsv: String) -> Unit = { _, _ -> },
    hasTrainingHistory: Boolean = false,
    quickWater: (() -> Unit)? = null,
    savedPlans: List<app.rynpace.github.data.local.WorkoutRoutineEntity> = emptyList(),
    selectedPlanDay: String? = null,
    selectPlanDay: (String) -> Unit = {},
    requestCheckIn: Boolean = false,
    consumeCheckIn: () -> Unit = {},
    onStartPlan: (String, List<app.rynpace.github.data.RoutineExerciseSpec>) -> Unit = { _, _ -> onJumpToTrain() },
    onMarkDevicePermissionsPromptSeen: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val diaryDates by viewModel.diaryDates.collectAsStateWithLifecycle()
    val loggedDays = remember(diaryDates) { diaryDates.toSet() }
    val todaySummary by viewModel.todaySummary.collectAsStateWithLifecycle()
    val readinessVerdict by viewModel.readinessVerdict.collectAsStateWithLifecycle()
    var calendarDate by rememberSaveable(state.todayDateKey) { mutableStateOf(state.todayDateKey) }
    val weekEnd = calendarDate.coerceAtMost(state.todayDateKey)
    val badges by viewModel.badges.collectAsStateWithLifecycle()
    val hybridLoad by viewModel.hybridLoad.collectAsStateWithLifecycle()
    val rootCauseDiagnostics by viewModel.rootCauseDiagnostics.collectAsStateWithLifecycle()
    val allInjuries by viewModel.allInjuries.collectAsStateWithLifecycle()
    val cycleLogs by viewModel.cycleLogs.collectAsStateWithLifecycle()
    val mobilityRomLogs by viewModel.mobilityRomLogs.collectAsStateWithLifecycle()
    val recentBiometrics by viewModel.recentBiometrics.collectAsStateWithLifecycle()
    val recentReadinessLogs by viewModel.recentReadinessLogs.collectAsStateWithLifecycle()
    val statusMsg by viewModel.statusMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val contextLabels = androidx.compose.ui.platform.LocalResources.current

    val cycleGuidance = remember(cycleLogs, prefs.cycleTrackingEnabled, prefs.cycleLengthDays, state.todayDateKey) {
        if (prefs.cycleTrackingEnabled) {
            app.rynpace.github.data.UnifiedFitnessIntelligence.computeCycleGuidance(
                cycleLogs = cycleLogs,
                cycleLengthDays = prefs.cycleLengthDays,
                todayKey = state.todayDateKey
            )
        } else null
    }
    val isStreakPaused = prefs.streakPauseReason.isNotBlank() &&
        prefs.streakPauseUntilDateKey >= state.todayDateKey

    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Overview, 1 = Recovery
    var showAddHabitDialog by remember { mutableStateOf(false) }
    var showRecoveryTools by rememberSaveable { mutableStateOf(false) }
    var showReadinessDialog by rememberSaveable(state.todayDateKey) { mutableStateOf(false) }
    LaunchedEffect(requestCheckIn) {
        if (requestCheckIn) {
            showReadinessDialog = true
            consumeCheckIn()
        }
    }
    var showStepGoalDialog by remember { mutableStateOf(false) }
    var showPainDialog by remember { mutableStateOf(false) }
    var showCycleDialog by remember(prefs.cycleTrackingEnabled) { mutableStateOf(false) }
    var showRomDialog by remember { mutableStateOf(false) }
    var showStreakPauseDialog by remember { mutableStateOf(false) }
    var showCustomizeLayoutDialog by rememberSaveable { mutableStateOf(false) }
    var activeMobilityRoutine by remember { mutableStateOf<MobilityRoutine?>(null) }
    var preview by remember { mutableStateOf<WeeklyShareReport?>(null) }
    var showSecondaryInsights by rememberSaveable { mutableStateOf(false) }
    val shareScope = androidx.compose.runtime.rememberCoroutineScope()
    var permissionRefreshTick by remember { mutableIntStateOf(0) }
    var todayCardLayout by remember(prefs.todayCardOrderCsv, prefs.todayCardHiddenCsv) {
        mutableStateOf(
            TodayCardLayoutCodec.decode(
                orderCsv = prefs.todayCardOrderCsv,
                hiddenCsv = prefs.todayCardHiddenCsv
            )
        )
    }
    val applyTodayCardLayout: (TodayCardLayout) -> Unit = { next ->
        todayCardLayout = next
        onUpdateTodayCardLayout(
            TodayCardLayoutCodec.encodeOrder(next.orderedIds),
            TodayCardLayoutCodec.encodeHidden(next.hiddenIds)
        )
    }

    val activityPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        PermissionPromptHelper.recordPromptResult(
            context = context,
            permission = Manifest.permission.ACTIVITY_RECOGNITION,
            granted = granted
        )
        permissionRefreshTick++
        viewModel.onActivityPermissionUpdated(granted)
        if (!granted) {
            onShowMessage(contextLabels.getString(R.string.tracking_step_denied))
        }
    }

    val todayHealthConnectContract = remember { app.rynpace.github.data.platform.SafeHealthConnectPermissionContract() }
    val todayHealthConnectLauncher = rememberLauncherForActivityResult(
        contract = todayHealthConnectContract
    ) { granted ->
        viewModel.onHealthConnectPermissionsResult(granted)
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDateIfChanged()
                permissionRefreshTick++
                val action = PermissionPromptHelper.resolveActionForContext(
                    context = context,
                    permission = Manifest.permission.ACTIVITY_RECOGNITION
                )
                if (action == FeaturePermissionAction.ALREADY_GRANTED ||
                    action == FeaturePermissionAction.NOT_REQUIRED_ON_OS
                ) {
                    viewModel.onActivityPermissionUpdated(true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val stepPermissionAction = remember(permissionRefreshTick, state.hasActivityPermission) {
        PermissionPromptHelper.resolveActionForContext(
            context = context,
            permission = Manifest.permission.ACTIVITY_RECOGNITION
        )
    }

    LaunchedEffect(statusMsg) {
        statusMsg?.let {
            onShowMessage(it.resolve(contextLabels))
            viewModel.consumeStatusMessage()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
        ) {
            CoreMetricScreenHeader(
                title = prefs.displayName.takeIf { it.isNotBlank() }?.let { stringResource(R.string.ux_home_title, it) }
                    ?: stringResource(R.string.tracking_today),
                subtitle = CoreMetricDomain.shortDateLabel(state.todayDateKey),
                onOpenSettings = onOpenSettings,
                trailingContent = {
                    if (selectedSubTab == 0) {
                        IconButton(
                            onClick = { showCustomizeLayoutDialog = true },
                            modifier = Modifier.testTag("today_customize_layout_button")
                        ) {
                            Icon(Icons.Default.Tune, stringResource(R.string.a11y_customize_today_cards))
                        }
                    }
                }
            )
            app.rynpace.github.ui.components.RecentRemoval(
                viewModel.pendingUndoDeletions.collectAsStateWithLifecycle().value,
                viewModel::undoDeletion, viewModel::dismissUndo
            )

            SegmentedSubTabBar(
                tabs = listOf(stringResource(R.string.tracking_overview), stringResource(R.string.tracking_recovery)),
                selectedIndex = selectedSubTab,
                onSelect = { selectedSubTab = it }
            )

            Spacer(Modifier.height(6.dp))

            val overviewScroll = androidx.compose.foundation.lazy.rememberLazyListState()
            val recoveryScroll = androidx.compose.foundation.lazy.rememberLazyListState()
            LazyColumn(
                state = if (selectedSubTab == 0) overviewScroll else recoveryScroll,
                modifier = Modifier.fillMaxSize().testTag("wellness_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (selectedSubTab == 0) {
                    if (!prefs.hasSeenDevicePermissionsPrompt) {
                        item(key = "device_access_setup_banner") {
                            DeviceAccessSetupBanner(
                                hasSeenPrompt = prefs.hasSeenDevicePermissionsPrompt,
                                healthConnectGranted = state.healthConnectPermissionsGranted,
                                onConnectHealth = {
                                    val perms = viewModel.healthConnectManager.permissionsForConnect(includeWrite = false)
                                    val liveAvail = viewModel.healthConnectManager.checkAvailability()
                                    if (liveAvail == app.rynpace.github.data.platform.HealthConnectAvailability.AVAILABLE &&
                                        todayHealthConnectContract.canResolvePermissionActivity(context, perms)
                                    ) {
                                        runCatching { todayHealthConnectLauncher.launch(perms) }.onFailure {
                                            runCatching {
                                                context.startActivity(
                                                    app.rynpace.github.data.platform.HealthConnectManager.createManageSettingsIntent(context)
                                                )
                                            }
                                        }
                                    } else {
                                        runCatching {
                                            context.startActivity(
                                                app.rynpace.github.data.platform.HealthConnectManager.createManageSettingsIntent(context)
                                            )
                                        }
                                    }
                                },
                                onMarkSeen = onMarkDevicePermissionsPromptSeen
                            )
                        }
                    }
                    if (activeTrainingTitle != null) {
                        item(key = "ongoing_workout") {
                            TodayTrainingCard(todaySummary, activeTrainingTitle, prefs, onJumpToTrain)
                        }
                    }
                    if (isStreakPaused) {
                        item(key = "streak_pause_banner") {
                            StreakRecoveryPauseBanner(
                                reason = prefs.streakPauseReason,
                                untilDateKey = prefs.streakPauseUntilDateKey,
                                onResumeNormal = onClearStreakPause
                            )
                        }
                    }

                    if (todayCardLayout.hiddenIds.isNotEmpty()) {
                        item(key = "today_layout_controls") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    pluralStringResource(
                                        R.plurals.feature_hidden_cards,
                                        todayCardLayout.hiddenIds.size,
                                        todayCardLayout.hiddenIds.size
                                    ),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelMedium
                                )
                                TextButton(
                                    onClick = { applyTodayCardLayout(TodayCardLayoutCodec.showAll(todayCardLayout)) },
                                    modifier = Modifier.testTag("today_restore_all_cards_button")
                                ) { Text(stringResource(R.string.ui_show_all)) }
                            }
                        }
                    }

                    if (todayCardLayout.visibleOrderedIds.isEmpty()) {
                        item(key = "today_all_cards_hidden_state") {
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("today_all_hidden_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.ui_all_today_cards_are_hidden),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = stringResource(R.string.ui_your_logged_workouts_meals_steps_habits_and_readiness_data),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { applyTodayCardLayout(TodayCardLayoutCodec.resetDefault()) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("today_all_hidden_restore_button")
                                    ) {
                                        Text(stringResource(R.string.ui_restore_default_cards))
                                    }
                                }
                            }
                        }
                    } else {
                        todayCardLayout.visibleOrderedIds.forEach { cardId ->
                            when (cardId) {
                                TodayCardId.ESSENTIALS -> item(key = cardId.stableKey) {
                                    Column(
                                        Modifier.testTag("today_card_slot_${cardId.stableKey}"),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (activeTrainingTitle == null) {
                                            val catalog = remember(savedPlans) { app.rynpace.github.ui.workout.PlanRoutine.catalog(savedPlans) }
                                            val plan = remember(catalog, prefs.weeklySplitScheduleJson) {
                                                app.rynpace.github.ui.workout.TrainingPlan.read(prefs.weeklySplitScheduleJson).bind(catalog)
                                            }
                                            val day = runCatching { java.time.LocalDate.parse(selectedPlanDay ?: state.todayDateKey) }.getOrElse { java.time.LocalDate.now() }
                                            val today = day.toString() == state.todayDateKey
                                            val routine = plan.session(day, catalog)
                                            TodayTrainingCard(
                                                todaySummary,
                                                null,
                                                prefs,
                                                onJumpToTrain,
                                                routine?.title,
                                                plan.slot(day).rest,
                                                selectedDay = if (today) null else day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)),
                                                onStart = if (today && routine != null && todaySummary.workoutsTodayCount == 0)
                                                    ({ onStartPlan(routine.title, routine.specs) }) else null
                                            )
                                        }
                                        TodayDashboard(
                                            state = state,
                                            summary = todaySummary,
                                            verdict = readinessVerdict,
                                            prefs = prefs,
                                            onFuel = onJumpToFuel,
                                            onLogMeal = onLogMeal,
                                            onWater = quickWater ?: { viewModel.quickAddWater(if (prefs.waterUnit == WaterUnit.OZ) 237 else 250) },
                                            onSettings = onOpenSettings,
                                            onReadiness = { showReadinessDialog = true },
                                            onRecovery = { selectedSubTab = 1 },
                                            activeDateKeys = loggedDays + setOfNotNull(
                                                state.todayDateKey.takeIf {
                                                    todaySummary.consumedCalories > 0 ||
                                                        todaySummary.workoutsTodayCount > 0 ||
                                                        state.todaySteps.steps >= 1000
                                                }
                                            ),
                                            todayDateKey = state.todayDateKey
                                        )
                                    }
                                }

                                TodayCardId.STEPS -> item(key = cardId.stableKey) {
                                    Box(modifier = Modifier.testTag("today_card_slot_${cardId.stableKey}")) {
                                        DailyStepCounterCard(
                                            state = state,
                                            prefs = prefs,
                                            permissionAction = stepPermissionAction,
                                            onRequestSensorPermission = {
                                                when (stepPermissionAction) {
                                                    FeaturePermissionAction.ALREADY_GRANTED,
                                                    FeaturePermissionAction.NOT_REQUIRED_ON_OS -> {
                                                        viewModel.onActivityPermissionUpdated(true)
                                                    }
                                                    FeaturePermissionAction.REQUEST_RUNTIME_PERMISSION -> {
                                                        activityPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                                    }
                                                    FeaturePermissionAction.OPEN_APP_SETTINGS -> {
                                                        PermissionPromptHelper.openAppSettings(context)
                                                    }
                                                }
                                            },
                                            onOpenAppSettings = { PermissionPromptHelper.openAppSettings(context) },
                                            onAddSteps = viewModel::addManualSteps,
                                            onEditGoalClick = { showStepGoalDialog = true }
                                        )
                                    }
                                }

                                TodayCardId.HABITS -> item(key = cardId.stableKey) {
                                    // Daily supplements live in their dedicated card in Fuel → Daily Supplement Stack.
                                    val lifestyleHabits = remember(state.habits) {
                                        state.habits.filterNot { it.habit.category.equals("Supplement", ignoreCase = true) }
                                    }
                                    Column(modifier = Modifier.testTag("today_card_slot_${cardId.stableKey}")) {
                                        DailyHabitsCard(
                                            habits = lifestyleHabits,
                                            completedCount = lifestyleHabits.count { it.completedToday },
                                            onToggleHabit = viewModel::toggleHabit,
                                            onDeleteHabit = viewModel::deleteHabit,
                                            onAddHabitClick = { showAddHabitDialog = true }
                                        )
                                    }
                                }

                                TodayCardId.READINESS -> item(key = cardId.stableKey) {
                                    Column(
                                        modifier = Modifier.testTag("today_card_slot_${cardId.stableKey}"),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OvernightVitalsAndRadarCard(
                                            biometrics = recentBiometrics,
                                            readinessLogs = recentReadinessLogs,
                                            todaySteps = state.todaySteps.steps,
                                            workoutsTodayCount = todaySummary.workoutsTodayCount,
                                            todaySleepHoursOverride = readinessVerdict.sleepHours,
                                            todayRhrOverride = todaySummary.restingHrBpm,
                                            onOpenCheckIn = { showReadinessDialog = true },
                                            onOpenRecovery = { selectedSubTab = 1 }
                                        )
                                        if (state.todayReadiness == null && !readinessVerdict.hasSufficientData) {
                                            TextButton({ showReadinessDialog = true },
                                                Modifier.fillMaxWidth().testTag("today_check_prompt")) {
                                                Text(stringResource(R.string.rp_check_prompt))
                                            }
                                        }
                                    }
                                }

                                TodayCardId.INSIGHTS -> {
                                    item(key = cardId.stableKey) {
                                        Card(
                                            shape = RoundedCornerShape(20.dp),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier.testTag("today_card_slot_${cardId.stableKey}")
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 56.dp)
                                                    .clickable { showSecondaryInsights = !showSecondaryInsights }
                                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                                    .testTag("today_insights_expand_toggle"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = stringResource(R.string.ui_coaching_load_weekly_insights),
                                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                                    )
                                                    Text(
                                                        text = if (showSecondaryInsights) {
                                                            stringResource(R.string.feature_collapse_guidance)
                                                        } else {
                                                            stringResource(R.string.feature_expand_guidance)
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Icon(
                                                    imageVector = if (showSecondaryInsights) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                    contentDescription = if (showSecondaryInsights) stringResource(R.string.tracking_hide_coaching) else stringResource(R.string.tracking_show_coaching),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                    item(key = "insights_calendar") {
                                        WeekBrowser(state.todayDateKey, loggedDays, viewModel, prefs.waterUnit,
                                            selected = calendarDate, onDateSelected = { calendarDate = it },
                                            openDiary = onOpenDiaryDay)
                                    }
                                    if (showSecondaryInsights) {
                                        // Contextual AI Coach Nudge Pill (preserves AI Hub deep link)
                                        item(key = "insights_ai_nudge") {
                                            val aiController = LocalAiHubController.current
                                            val nudgeMessage = if (!todaySummary.hasNutritionTargets) {
                                                when {
                                                    todaySummary.workoutsTodayCount == 0 ->
                                                        stringResource(R.string.tracking_lift)
                                                    else ->
                                                        stringResource(R.string.tracking_guest_meals)
                                                }
                                            } else {
                                                val proteinLeft = (todaySummary.proteinTargetG - todaySummary.consumedProteinG).coerceAtLeast(0)
                                                when {
                                                    proteinLeft > 25 -> stringResource(R.string.tracking_protein_left, proteinLeft)
                                                    todaySummary.workoutsTodayCount == 0 -> stringResource(R.string.tracking_lift)
                                                    else -> stringResource(R.string.tracking_macro_tips)
                                                }
                                            }
                                            AiCoachNudgePill(
                                                badgeText = if (!readinessVerdict.limitedEvidence && readinessVerdict.hasSufficientData && (readinessVerdict.score ?: 0) >= 78) {
                                                    stringResource(R.string.tracking_peak)
                                                } else {
                                                    stringResource(R.string.tracking_nudge)
                                                },
                                                message = nudgeMessage,
                                                onClick = { aiController.onOpenAiHub(0) }
                                            )
                                        }
                                        // Unified Hybrid Load (ACWR) & Permission-to-Rest Card
                                        item(key = "insights_acwr") {
                                            HybridLoadAcwrCard(
                                                report = hybridLoad,
                                                isStreakPaused = isStreakPaused,
                                                onOpenRecoveryPause = { showStreakPauseDialog = true }
                                            )
                                        }
                                        // Cross-Domain Root-Cause Diagnostic ("Why Am I Stalling?")
                                        item(key = "insights_diagnostics") {
                                            RootCauseDiagnosticCard(diagnostics = rootCauseDiagnostics)
                                        }
                                        // Weekly Review & Consistency Score + Optional Coaching Insights + Share Card
                                        item(key = "insights_weekly_review") {
                                            val week = remember(viewModel, weekEnd) { viewModel.reviewEndingOn(weekEnd) }
                                            val weeklyReview by week.collectAsStateWithLifecycle(initialValue = WeeklyReviewSummary())
                                            if (weeklyReview.endDate != weekEnd) {
                                                androidx.compose.material3.CircularProgressIndicator()
                                                return@item
                                            }
                                            WeeklyReviewCard(
                                                review = weeklyReview,
                                                current = weekEnd == state.todayDateKey,
                                                resetWeek = { calendarDate = state.todayDateKey },
                                                prefs = prefs,
                                                aiWeeklyReviewText = aiWeeklyReviewText,
                                                isAnalyzingWeeklyAi = isAnalyzingWeeklyAi,
                                                aiWeeklyError = aiWeeklyError,
                                                onRunWeeklyAiReview = onRunWeeklyAiReview,
                                                onShareWeeklyCard = {
                                                    preview = WeeklyShareReport(
                                                        period = weeklyReview.period(contextLabels),
                                                        consistencyScore = weeklyReview.consistencyScore,
                                                        workoutsThisWeek = weeklyReview.workoutsThisWeek,
                                                        totalVolumeWeekKg = weeklyReview.totalVolumeWeekKg,
                                                        avgCalories7d = weeklyReview.avgCalories7d,
                                                        calorieTarget = weeklyReview.calorieTarget,
                                                        stepDays = weeklyReview.stepDays,
                                                        calorieDays = weeklyReview.calorieDays,
                                                        cardioCount = weeklyReview.cardioCount,
                                                        avgSteps7d = weeklyReview.avgSteps7d,
                                                        weightDeltaKg = weeklyReview.weightDeltaKg,
                                                        headlineInsight = weeklyReview.coachingInsights.firstOrNull()?.resolve(contextLabels)
                                                            ?: contextLabels.getString(R.string.weekly_share_fallback)
                                                    )
                                                }
                                            )
                                        }
                                        // Badges & Milestones strip
                                        if (badges.isNotEmpty()) {
                                            item(key = "insights_badges") {
                                                MilestonesBadgesCard(badges = badges)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item(key = "recovery_inputs") {
                        ReadinessCheckInCard(state, readinessVerdict) { showReadinessDialog = true }
                    }
                    item {
                        TextButton({ showRecoveryTools = !showRecoveryTools },
                            Modifier.fillMaxWidth().testTag("recovery_tools")) {
                            Text(stringResource(R.string.ux_specialists))
                        }
                    }
                    if (showRecoveryTools) {
                    item {
                        InjuryPainBodyMapCard(
                            injuries = allInjuries,
                            onAddPainClick = { showPainDialog = true },
                            onResolveInjury = viewModel::resolveInjury,
                            onDeleteInjury = viewModel::deleteInjury
                        )
                    }
                    item {
                        CycleSyncedTrainingCard(
                            cycleEnabled = prefs.cycleTrackingEnabled,
                            guidance = cycleGuidance,
                            onEnableCycleMode = onEnableCycleMode,
                            onCheckInClick = { showCycleDialog = true }
                        )
                    }
                    item {
                        MobilityRomTrackerCard(
                            romLogs = mobilityRomLogs,
                            onAddRomClick = { showRomDialog = true },
                            onDeleteRom = viewModel::deleteMobilityRomLog
                        )
                    }
                    }
                    item {
                    if (hasTrainingHistory) {
                        Text(stringResource(R.string.ux_load_info), style = MaterialTheme.typography.bodySmall)
                        MuscleRecoveryHeatmapCard(statuses = muscleRecovery)
                    } else Text(stringResource(R.string.ux_no_training))
                    }
                    if (showRecoveryTools) item {
                        MobilityRoutinesCard(
                            onStartRoutine = { routine -> activeMobilityRoutine = routine }
                        )
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    if (showCustomizeLayoutDialog) {
        TodayCustomizeLayoutDialog(
            layout = todayCardLayout,
            onMoveUp = { applyTodayCardLayout(TodayCardLayoutCodec.moveUp(todayCardLayout, it)) },
            onMoveDown = { applyTodayCardLayout(TodayCardLayoutCodec.moveDown(todayCardLayout, it)) },
            onSetVisible = { cardId, visible ->
                applyTodayCardLayout(TodayCardLayoutCodec.setCardVisible(todayCardLayout, cardId, visible))
            },
            onResetDefault = {
                applyTodayCardLayout(TodayCardLayoutCodec.resetDefault())
            },
            onDismiss = { showCustomizeLayoutDialog = false }
        )
    }

    if (showAddHabitDialog) {
        AddHabitDialog(
            onDismiss = { showAddHabitDialog = false },
            onSave = { name, cat, target ->
                viewModel.addHabit(name, cat, target)
                showAddHabitDialog = false
            }
        )
    }

    preview?.let { report ->
        RecapPreview(report, prefs, onDismiss = { preview = null }) {
            if (preview != null) {
                preview = null
                shareScope.launch {
                    ShareCardGenerator.shareWeeklySummaryCard(context, report, prefs.weightUnit)
                        .onFailure { err -> onShowMessage(err.localizedMessage ?: contextLabels.getString(R.string.weekly_share_failure)) }
                }
            }
        }
    }

    if (showReadinessDialog) {
        ReadinessCheckInDialog(
            existing = state.todayReadiness,
            onDismiss = { showReadinessDialog = false },
            onSave = { sleep, energy, soreness, stress, notes ->
                viewModel.saveReadiness(sleep, energy, soreness, stress, notes)
                showReadinessDialog = false
            }
        )
    }

    if (showStepGoalDialog) {
        EditStepGoalDialog(
            currentGoal = state.todaySteps.goalSteps,
            onDismiss = { showStepGoalDialog = false },
            onSave = { goal ->
                viewModel.updateStepGoal(goal)
                showStepGoalDialog = false
            }
        )
    }

    if (showPainDialog) {
        LogInjuryPainDialog(
            onDismiss = { showPainDialog = false },
            onSave = { region, side, scale, type, notes ->
                viewModel.addInjuryLog(region, side, scale, type, notes)
                showPainDialog = false
            }
        )
    }

    if (prefs.cycleTrackingEnabled && showCycleDialog) {
        CycleCheckInDialog(
            onDismiss = { showCycleDialog = false },
            onSave = { isPeriodStart, phaseOverride, symptoms, mood, notes ->
                viewModel.addCycleLog(isPeriodStart, phaseOverride, symptoms, mood, notes)
                showCycleDialog = false
            }
        )
    }

    if (showRomDialog) {
        LogMobilityRomDialog(
            onDismiss = { showRomDialog = false },
            onSave = { metric, score, unit, side, notes ->
                viewModel.addMobilityRomLog(metric, score, unit, side, notes)
                showRomDialog = false
            }
        )
    }

    if (showStreakPauseDialog) {
        StreakRecoveryPauseDialog(
            onDismiss = { showStreakPauseDialog = false },
            onActivatePause = { reason, days ->
                val untilKey = CoreMetricDomain.shiftDateKey(state.todayDateKey, days)
                onActivateStreakPause(reason, untilKey)
                showStreakPauseDialog = false
            }
        )
    }

    activeMobilityRoutine?.let { routine ->
        ModalBottomSheet(
            onDismissRequest = { activeMobilityRoutine = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            MobilityRoutinePlayerSheet(
                routine = routine,
                onCompleted = viewModel::completeMobilityRoutine,
                onDismiss = { activeMobilityRoutine = null }
            )
        }
    }
}

@Composable
private fun TodayTrainingCard(summary: TodayCrossTabSummary, activeTitle: String?,
    prefs: UserPreferences, onOpen: () -> Unit, lift: String? = null, rest: Boolean = false,
    selectedDay: String? = null, onStart: (() -> Unit)? = null) {
    val trained = selectedDay == null && summary.workoutsTodayCount > 0
    Surface(modifier = Modifier.fillMaxWidth(),
        color = app.rynpace.github.ui.theme.DarkSurface, shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, HeroBorderRim)) {
        Box(Modifier.heightIn(min = 148.dp), contentAlignment = Alignment.CenterStart) {
            BoundedDrawableImage(if (rest) R.drawable.img_hero_plasma_recovery_1797720732537 else R.drawable.rynpace_train, null,
                Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(
                listOf(Color(0xFF08090C), Color(0xD908090C), Color(0x2608090C)))))
            Column(Modifier.fillMaxWidth(.84f).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(selectedDay ?: stringResource(R.string.rynpace_today_training), color = PlasmaMagentaBright,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily, letterSpacing = 1.sp))
                Text(activeTitle ?: if (trained) stringResource(R.string.feature_workouts_logged, summary.workoutsTodayCount)
                    else lift ?: stringResource(if (rest) R.string.rp_recovery else R.string.rynpace_strength), color = HeroTextPrimary,
                    style = MaterialTheme.typography.headlineMedium)
                if (trained) Text(UnitFormatters.formatVolume(summary.workoutVolumeTodayKg, prefs.weightUnit),
                    color = HeroTextPrimary, style = MaterialTheme.typography.labelMedium)
                if (onStart != null) {
                    Button(onStart, Modifier.testTag("today_start_plan")) {
                        Text(stringResource(R.string.a11y_start_workout))
                    }
                }
                TextButton(onOpen, Modifier.testTag("today_summary_workout_tile")) {
                    Text(stringResource(when {
                        activeTitle != null -> R.string.rynpace_resume
                        trained -> R.string.rynpace_review
                        else -> R.string.ux_view_plan
                    }), color = Color.White)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Color.White, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun MilestonesBadgesCard(badges: List<AchievementBadge>) {
    val earnedCount = badges.count { it.earned }
    Card(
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = CarbsAmber)
                    Text(stringResource(R.string.ui_milestones_badges), style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = stringResource(R.string.feature_badge_total, earnedCount, badges.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = ProteinEmerald
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(badges, key = { it.id }) { badge ->
                    val status = stringResource(if (badge.earned) R.string.weekly_earned else R.string.weekly_locked)
                    Surface(
                        modifier = Modifier.semantics(mergeDescendants = true) { stateDescription = status },
                        shape = RoundedCornerShape(14.dp),
                        color = if (badge.earned) ProteinEmerald.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            1.dp,
                            if (badge.earned) ProteinEmerald.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .width(124.dp)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.EmojiEvents,
                                contentDescription = null,
                                tint = if (badge.earned) CarbsAmber else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(badge.title),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (badge.earned) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(badge.subtitle),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyStepCounterCard(
    state: WellnessUiState,
    prefs: UserPreferences,
    permissionAction: FeaturePermissionAction,
    onRequestSensorPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onAddSteps: (Int) -> Unit,
    onEditGoalClick: () -> Unit
) {
    val steps = state.todaySteps.steps
    val goal = state.todaySteps.goalSteps.coerceAtLeast(1000)
    val progress = (steps.toFloat() / goal.toFloat()).coerceIn(0f, 1f)

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(stringResource(R.string.ui_daily_steps), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = when {
                                state.hasHardwareStepSensor && state.hasActivityPermission -> stringResource(R.string.tracking_sensor_active)
                                state.hasHardwareStepSensor && permissionAction == FeaturePermissionAction.OPEN_APP_SETTINGS ->
                                    stringResource(R.string.tracking_sensor_denied)
                                state.hasHardwareStepSensor -> stringResource(R.string.tracking_sensor_optional)
                                else -> stringResource(R.string.tracking_sensor_manual)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = onEditGoalClick) {
                    Text(stringResource(R.string.feature_step_goal, (goal / 1000.0).let { if (it % 1.0 == 0.0) "${it.toInt()}k" else String.format(Locale.US, "%.1fk", it) }))
                }
            }

            Text(stringResource(R.string.rp_sources), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall)
            state.healthConnectSnapshot?.let { snap ->
                snap.todaySteps?.let { count ->
                    Text(stringResource(R.string.rp_health, count, snap.resolvedSourceSummary),
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                val stepPct = (progress * 100).toInt()
                val dailyStepsContentDescription = stringResource(R.string.a11y_daily_steps_content_description, String.format(Locale.US, "%,d", steps), String.format(Locale.US, "%,d", goal), stepPct)
                val dailyStepsStateDescription = stringResource(R.string.a11y_daily_steps_state_description, stepPct)
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .semantics(mergeDescendants = true) {
                            progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                            contentDescription = dailyStepsContentDescription
                            stateDescription = dailyStepsStateDescription
                        }
                        .testTag("daily_steps_ring_gauge"),
                    contentAlignment = Alignment.Center
                ) {
                    val trackColor = MaterialTheme.colorScheme.surfaceVariant
                    val proteinInk = app.rynpace.github.ui.theme.RynpaceTheme.colors.proteinInk
                    val ringColor = if (progress >= 1f) proteinInk else MaterialTheme.colorScheme.primary
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .clearAndSetSemantics {}
                    ) {
                        val stroke = 10.dp.toPx()
                        val inset = stroke / 2f
                        val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
                        val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
                        drawArc(trackColor, -90f, 360f, false, topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                        drawArc(ringColor, -90f, 360f * progress, false, topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = String.format(Locale.US, "%,d", steps),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = stringResource(R.string.feature_step_percent, stepPct),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.feature_distance_walked, UnitFormatters.formatDistance(state.estimatedStepKm, prefs.distanceUnit)),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = stringResource(R.string.feature_step_estimate, state.estimatedStepKcal),
                        style = MaterialTheme.typography.bodySmall,
                        color = app.rynpace.github.ui.theme.RynpaceTheme.colors.proteinInk
                    )
                    if (state.hasHardwareStepSensor && !state.hasActivityPermission) {
                        Text(
                            text = if (permissionAction == FeaturePermissionAction.OPEN_APP_SETTINGS) {
                                stringResource(R.string.permission_denied_settings_hint)
                            } else {
                                stringResource(R.string.steps_permission_rationale)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (permissionAction == FeaturePermissionAction.OPEN_APP_SETTINGS) {
                            OutlinedButton(
                                onClick = onOpenAppSettings,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("steps_open_settings_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(stringResource(R.string.permission_open_settings))
                            }
                        } else {
                            Button(
                                onClick = onRequestSensorPermission,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("enable_step_sensor_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(stringResource(R.string.ui_enable_step_sensor))
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(500, 1000, 2500).forEach { add ->
                    FilledTonalButton(
                        onClick = { onAddSteps(add) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("add_steps_$add"),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Text(stringResource(R.string.feature_quick_water, add), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadinessCheckInCard(
    state: WellnessUiState,
    verdict: CompositeReadinessVerdict,
    onCheckInClick: () -> Unit
) {
    val resources = androidx.compose.ui.platform.LocalResources.current
    val log = state.todayReadiness
    val numericScore = if (verdict.hasSufficientData) verdict.score else null
    val accent = when {
        numericScore == null -> HydrationSky
        numericScore >= 78 -> PlasmaMagenta
        numericScore >= 55 -> CarbsAmber
        else -> FatRose
    }

    ObsidianHeroCard(
        glowAccent = accent,
        secondaryGlow = PlasmaIce,
        modifier = Modifier.testTag("readiness_verdict_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val readinessDescription = if (numericScore != null) {
                stringResource(R.string.tracking_readiness, stringResource(R.string.tracking_whole_number, numericScore), verdict.displayTier.resolve(resources))
            } else {
                stringResource(R.string.tracking_pending)
            }
            val readinessFraction = ((numericScore ?: 0) / 100f).coerceIn(0f, 1f)
            val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            val readinessRingSize = if (fontScale >= 1.4f) 108.dp else 82.dp
            AnimatedActivityRing(
                progress = readinessFraction,
                ringColor = accent,
                size = readinessRingSize,
                strokeWidth = 7.dp,
                modifier = Modifier
                    .semantics(mergeDescendants = true) {
                        progressBarRangeInfo = ProgressBarRangeInfo(readinessFraction, 0f..1f)
                        contentDescription = readinessDescription
                    }
                    .testTag("readiness_score_ring_semantics")
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = numericScore?.toString() ?: "—",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = TelemetryMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp
                        ),
                        color = HeroTextPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = if (numericScore != null) stringResource(R.string.feature_score_denominator) else stringResource(R.string.feature_choice_pending),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = HeroTextSecondary,
                        maxLines = 1
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = verdict.displayTier.resolve(resources),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = accent,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = verdict.verdictHeadline.resolve(resources),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = HeroTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        log != null -> stringResource(R.string.tracking_check_in, log.sleepQuality, log.energyLevel)
                        verdict.hasSufficientData -> stringResource(R.string.tracking_estimated_diary)
                        else -> stringResource(R.string.tracking_unlock)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = HeroTextSecondary
                )
            }
        }

        var showEvidence by rememberSaveable { mutableStateOf(false) }
        val evidence = verdict.evidence.resolve(resources)
        if (evidence.isNotBlank()) {
            TextButton(onClick = { showEvidence = !showEvidence }) {
                Text(if (showEvidence) stringResource(R.string.feature_choice_hide_readiness_details) else stringResource(R.string.feature_choice_what_influenced_this_estimate), color = HeroTextPrimary)
            }
            if (showEvidence) Text(evidence, color = HeroTextPrimary,
                style = MaterialTheme.typography.bodySmall)
        }
        Text(
            text = verdict.guidance.resolve(resources),
            style = MaterialTheme.typography.bodySmall,
            color = HeroTextSecondary
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(color = HeroTextPrimary)) {
                state.todayReadiness?.let { CheckInValues(it) }
                verdict.sleepDateKey?.let {
                    Text(stringResource(R.string.rp_check_date, CoreMetricDomain.shortDateLabel(it)))
                }
                listOf(verdict.sleepFactor, verdict.loadFactor, verdict.hydrationFactor).forEach { factor ->
                    Text(factor.resolve(resources))
                }
            }
        }

        Button(
            onClick = onCheckInClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("readiness_checkin_button"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Default.Favorite, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (log == null) stringResource(R.string.feature_choice_log_s_morning_check_in) else stringResource(R.string.feature_choice_update_morning_check_in))
        }
    }
}

@Composable
private fun DailyHabitsCard(
    habits: List<HabitWithStatus>,
    completedCount: Int,
    onToggleHabit: (HabitWithStatus) -> Unit,
    onDeleteHabit: (Long) -> Unit,
    onAddHabitClick: () -> Unit
) {
    val ratio = if (habits.isEmpty()) 0f else completedCount.toFloat() / habits.size.toFloat()
    Card(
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
                Column {
                    Text(stringResource(R.string.ui_daily_habits), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(R.string.feature_habits_completed, completedCount, habits.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onAddHabitClick,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("add_habit_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.ui_habit))
                }
            }

            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = ProteinEmerald,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            habits.forEach { item ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleHabit(item) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (item.completedToday) ProteinEmerald.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(
                        1.dp,
                        if (item.completedToday) ProteinEmerald.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { onToggleHabit(item) }) {
                            Icon(
                                imageVector = if (item.completedToday) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = stringResource(R.string.a11y_toggle, item.habit.name),
                                tint = if (item.completedToday) ProteinEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.habit.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = stringResource(R.string.feature_habit_detail, categoryLabel(item.habit.category), item.habit.targetLabel),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (item.streakDays > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LocalFireDepartment,
                                    contentDescription = stringResource(R.string.a11y_streak),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = stringResource(R.string.feature_streak_length, item.streakDays),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        IconButton(onClick = confirmRemoval(item.habit.id, stringResource(R.string.tracking_habit, item.habit.name), stringResource(R.string.tracking_clear_history)) { onDeleteHabit(item.habit.id) }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = stringResource(R.string.a11y_delete, item.habit.name),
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

@Composable
private fun MobilityRoutinesCard(
    onStartRoutine: (MobilityRoutine) -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.SelfImprovement, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(stringResource(R.string.ui_guided_warm_up_mobility), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(R.string.ui_timed_routines_with_coaching_cues),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(CoreMetricDomain.mobilityRoutines, key = { it.id }) { routine ->
                    Surface(
                        modifier = Modifier
                            .width(210.dp)
                            .clickable { onStartRoutine(routine) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = routine.focusTag.uppercase(Locale.US),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = routine.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = pluralStringResource(R.plurals.feature_routine_duration, routine.steps.size, routine.totalMinutes, routine.steps.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Text(stringResource(R.string.ui_start_guided_timer), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}
