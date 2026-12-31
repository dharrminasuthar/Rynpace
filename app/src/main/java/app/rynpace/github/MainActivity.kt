package app.rynpace.github

import androidx.compose.material3.TextButton
import app.rynpace.github.ui.components.tabularNums
import app.rynpace.github.ui.components.tactilePress
import app.rynpace.github.ui.settings.rememberSettingsDocuments
import app.rynpace.github.ui.settings.ConnectedService
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalDensity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import app.rynpace.github.ui.workout.RestCompletionHost
import app.rynpace.github.ui.rememberShellTracking
import app.rynpace.github.ui.workout.deliverTimerAlerts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.rynpace.github.data.CoreMetricAppGraph
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AiCoachOrchestrator
import app.rynpace.github.data.ai.AiVaultRepository
import app.rynpace.github.data.ai.CoreMetricBridgeProcessHost
import app.rynpace.github.data.ai.CoreMetricBridgeService
import app.rynpace.github.data.ai.ExternalMcpClient
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.UnifiedAiProviderClient
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.platform.HealthConnectAvailability
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.platform.ReminderTapPayload
import app.rynpace.github.data.platform.SafeHealthConnectPermissionContract
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.platform.VibrationAlertHelper
import app.rynpace.github.data.platform.VoiceCueHelper
import app.rynpace.github.ui.reminders.HealthConnectPermissionsRationaleDialog
import app.rynpace.github.ui.reminders.ReminderTapActionDialog
import app.rynpace.github.ui.reminders.ReminderTapRouter
import app.rynpace.github.ui.reminders.ResolvedReminderRoute
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.widget.CoreMetricWidgetProvider
import app.rynpace.github.ui.ai.AiCoachViewModel
import app.rynpace.github.ui.ai.AiHubScreen
import app.rynpace.github.ui.ai.AiMealLoggerSheet
import app.rynpace.github.ui.ai.AiSplitArchitectSheet
import app.rynpace.github.ui.ai.AiTomorrowMealPlanSheet
import app.rynpace.github.ui.ai.AiWorkoutLoggerSheet
import app.rynpace.github.ui.components.AiHubController
import app.rynpace.github.ui.components.LocalAiHubController
import app.rynpace.github.ui.components.LocalThemeToggleController
import app.rynpace.github.ui.components.ThemeToggleController
import app.rynpace.github.ui.family.FamilyScreen
import app.rynpace.github.ui.family.FamilyViewModel
import app.rynpace.github.ui.nutrition.NutritionScreen
import app.rynpace.github.ui.nutrition.NutritionViewModel
import app.rynpace.github.ui.progress.ProgressScreen
import app.rynpace.github.ui.progress.ProgressViewModel
import app.rynpace.github.ui.settings.DataTransferViewModel
import app.rynpace.github.ui.settings.OnboardingPermissionsScreen
import app.rynpace.github.ui.settings.PrivacyLockOverlay
import app.rynpace.github.ui.settings.labelRes
import app.rynpace.github.ui.settings.SettingsScreen
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.theme.ObsidianDockBg
import app.rynpace.github.ui.theme.ObsidianDockBorder
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaMagentaFill
import app.rynpace.github.ui.theme.PlasmaMagentaBright
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.outlined.BarChart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.rynpace.github.ui.wellness.WellnessScreen
import app.rynpace.github.ui.wellness.WellnessViewModel
import app.rynpace.github.ui.workout.WorkoutScreen
import app.rynpace.github.ui.workout.WorkoutViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope

enum class CoreMetricTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TODAY("today", R.string.nav_today, Icons.Filled.Home, Icons.Outlined.Home),
    TRAIN("train", R.string.nav_train, Icons.Filled.FitnessCenter, Icons.Outlined.FitnessCenter),
    FUEL("fuel", R.string.nav_fuel, Icons.Filled.Restaurant, Icons.Outlined.Restaurant),
    STATS("stats", R.string.nav_stats, Icons.Filled.BarChart, Icons.Outlined.BarChart),
    FAMILY("family", R.string.nav_family, Icons.Filled.Groups, Icons.Outlined.Groups)
}

// Keep unconsumed external content in memory across rotation. Never put health text in a Bundle.
internal class EntryRequests : androidx.lifecycle.ViewModel() {
    val reply = MutableStateFlow<String?>(null)
    val reminder = MutableStateFlow<ReminderTapPayload?>(null)
    val rationale = MutableStateFlow(false)
    var confirmation by mutableStateOf<ResolvedReminderRoute?>(null)
}

open class MainActivity : ComponentActivity() {

    private val appGraph: CoreMetricAppGraph by lazy {
        CoreMetricAppGraph.getInstance(applicationContext)
    }

    private val preferencesRepository: UserPreferencesRepository
        get() = appGraph.preferencesRepository

    private val repository: CoreMetricRepository
        get() = appGraph.repository

    private val notificationHelper: NotificationHelper
        get() = appGraph.notificationHelper

    private val vibrationAlertHelper: VibrationAlertHelper
        get() = appGraph.vibrationAlertHelper

    private val voiceCueHelperLazy: Lazy<VoiceCueHelper> = lazy {
        VoiceCueHelper(applicationContext)
    }
    private val voiceCueHelper: VoiceCueHelper
        get() = voiceCueHelperLazy.value

    private val stepSensorManager: StepSensorManager
        get() = appGraph.stepSensorManager

    private val healthConnectManager: HealthConnectManager
        get() = appGraph.healthConnectManager

    private val aiVaultRepository: AiVaultRepository
        get() = appGraph.aiVaultRepository

    private val aiProviderClient: UnifiedAiProviderClient
        get() = appGraph.aiProviderClient

    private val externalMcpClient: ExternalMcpClient
        get() = appGraph.externalMcpClient

    private val agentApprovalCoordinator: AgentApprovalCoordinator
        get() = appGraph.agentApprovalCoordinator

    private val localMcpRestBridgeServer: LocalMcpRestBridgeServer
        get() = appGraph.localMcpRestBridgeServer

    private val aiCoachOrchestrator: AiCoachOrchestrator
        get() = appGraph.aiCoachOrchestrator

    private val widgetLaunch = WidgetLaunchRequestCoordinator()
    private val entries by lazy { androidx.lifecycle.ViewModelProvider(this)[EntryRequests::class.java] }
    private val pendingSharedAiReply get() = entries.reply
    private val pendingReminderTap get() = entries.reminder
    private val pendingHealthConnectRationale get() = entries.rationale

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeWidgetActionFromIntent(intent)
        consumeSharedTextFromIntent(intent)
        consumeReminderTapFromIntent(intent)
        consumeHealthConnectRationaleFromIntent(intent)
    }

    private fun consumeWidgetActionFromIntent(intent: Intent?) {
        if (widgetLaunch.enqueueFromIntent(intent, consumeExtra = true)) {
            entries.confirmation = null
            entries.reminder.value = null
            entries.reply.value = null
        }
    }

    private fun consumeSharedTextFromIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!shared.isNullOrBlank()) {
                widgetLaunch.discard()
                entries.reminder.value = null
                entries.confirmation = null
                pendingSharedAiReply.value = shared
                intent.removeExtra(Intent.EXTRA_TEXT)
            }
        }
    }

    private fun consumeReminderTapFromIntent(intent: Intent?) {
        val payload = NotificationHelper.extractReminderTapPayload(intent, consumeExtras = true)
        if (payload != null) {
            widgetLaunch.discard()
            entries.reply.value = null
            entries.confirmation = null
            pendingReminderTap.value = payload
        }
    }

    private fun consumeHealthConnectRationaleFromIntent(intent: Intent?) {
        if (ReminderTapRouter.isHealthConnectRationaleAction(intent?.action)) {
            pendingHealthConnectRationale.value = true
            intent?.action = Intent.ACTION_MAIN
        }
    }

    override fun onResume() {
        super.onResume()
        CoreMetricWidgetProvider.requestWidgetUpdate(applicationContext)
    }

    override fun onPause() {
        super.onPause()
        appGraph.stepSensorManagerIfInitialized()?.flushCheckpoint()
        CoreMetricWidgetProvider.requestWidgetUpdate(applicationContext)
    }

    override fun onDestroy() {
        // Flush any coalesced step checkpoint without instantiating unused helpers.
        appGraph.stepSensorManagerIfInitialized()?.flushCheckpoint()
        // Keep the on-device MCP/REST bridge running in CoreMetricBridgeService while enabled
        // across configuration changes or background app switches, and never lazily initialize
        // bridge infrastructure just to tear it down.
        val activeBridge = appGraph.activeBridgeServerOrNull()
        if (isFinishing && activeBridge != null && !activeBridge.runtimeState.value.isRunning) {
            activeBridge.stop()
            CoreMetricBridgeService.stop(applicationContext)
        }
        if (voiceCueHelperLazy.isInitialized()) {
            voiceCueHelperLazy.value.shutdown()
        }
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        app.rynpace.github.ui.components.BoundedBitmapDecoder.trimMemory(level)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        widgetLaunch.saveToBundle(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch(Dispatchers.IO) {
            app.rynpace.github.data.platform.BackupRehearsal.clean(applicationContext)
            app.rynpace.github.data.CsvExportHelper.cleanStaleExports(applicationContext)
        }
        widgetLaunch.restoreFromBundle(savedInstanceState)
        consumeWidgetActionFromIntent(intent)
        consumeSharedTextFromIntent(intent)
        consumeReminderTapFromIntent(intent)
        consumeHealthConnectRationaleFromIntent(intent)
        notificationHelper.createChannels()

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                Color.Transparent.toArgb(),
                Color.Transparent.toArgb()
            ),
            navigationBarStyle = SystemBarStyle.auto(
                Color.Transparent.toArgb(),
                Color.Transparent.toArgb()
            )
        )
        setContent {
            val prefsOrNull by preferencesRepository.preferencesFlow.collectAsStateWithLifecycle(initialValue = null)
            val prefs = prefsOrNull
            val scope = rememberCoroutineScope()

            val darkTheme = when (prefs?.themeMode) {
                ThemeMode.DARK, null -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            // Dynamically adapt status/navigation bar icon contrast when switching themes
            LaunchedEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(Color.Transparent.toArgb())
                } else {
                    SystemBarStyle.light(Color.Transparent.toArgb(), Color.Transparent.toArgb())
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
            }

            val themeController = remember(darkTheme) {
                ThemeToggleController(
                    isDarkTheme = darkTheme,
                    onToggleDarkMode = {
                        scope.launch {
                            preferencesRepository.setThemeMode(
                                if (darkTheme) ThemeMode.LIGHT else ThemeMode.DARK
                            )
                        }
                    }
                )
            }

            var firstAction by rememberSaveable { mutableStateOf(app.rynpace.github.ui.settings.FirstAction.EXPLORE) }
            CoreMetricTheme(
                darkTheme = darkTheme,
                dynamicColor = prefs?.dynamicColorEnabled ?: false
            ) {
                CompositionLocalProvider(LocalThemeToggleController provides themeController) {
                    if (prefs == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                        )
                    } else if (!prefs.hasCompletedOnboarding) {
                        OnboardingPermissionsScreen(
                            initialThemeMode = prefs.themeMode,
                            initialDynamicColor = prefs.dynamicColorEnabled,
                            onFinishOnboarding = { result ->
                            firstAction = result.firstAction
                                scope.launch {
                                    result.starter?.let { preferencesRepository.useStarter(it.order, it.pins) }
                                    if (result.skippedProfile) {
                                        preferencesRepository.skipOnboarding(
                                            themeMode = result.themeMode,
                                            dynamicColorEnabled = result.dynamicColorEnabled,
                                            permissionsPromptSeen = result.promptedPermissions
                                        )
                                        notificationHelper.syncScheduledReminders(
                                            prefs.copy(
                                                hasCompletedOnboarding = true,
                                                hasConfiguredProfile = false,
                                                themeMode = result.themeMode,
                                                dynamicColorEnabled = result.dynamicColorEnabled,
                                                hasSeenDevicePermissionsPrompt = result.promptedPermissions
                                            )
                                        )
                                    } else {
                                        preferencesRepository.completeOnboarding(
                                            useImperial = result.useImperial,
                                            avatarGender = result.avatarGender,
                                            themeMode = result.themeMode,
                                            dynamicColorEnabled = result.dynamicColorEnabled,
                                            goalWeightKg = result.goalWeightKg,
                                            primaryGoal = result.goal.name,
                                            biometricSex = result.biologicalSex.key,
                                            biometricAgeYears = result.ageYears,
                                            biometricHeightCm = result.heightCm,
                                            biometricWeightKg = result.weightKg,
                                            biometricActivityLevel = result.activityLevel.key,
                                            permissionsPromptSeen = result.promptedPermissions
                                        )
                                        repository.saveNutritionProfile(
                                            CoreMetricDomain.toProfileEntity(
                                                weightKg = result.weightKg,
                                                heightCm = result.heightCm,
                                                ageYears = result.ageYears,
                                                sex = result.biologicalSex,
                                                activity = result.activityLevel,
                                                goal = result.goal.fitnessGoal,
                                                targets = result.targets
                                            )
                                        )
                                        if (result.confirmedWeightKg && repository.getAllBiometricsOnce().isEmpty()) {
                                            repository.addBiometricLog(
                                                BiometricLogEntity(
                                                    dateKey = CoreMetricDomain.todayDateKey(),
                                                    weightKg = result.weightKg,
                                                    notes = "Onboarding baseline",
                                                    sourceType = "ONBOARDING"
                                                )
                                            )
                                        }
                                        val generatedPlan = app.rynpace.github.data.UnifiedPlanBuilder.build(
                                            app.rynpace.github.data.UnifiedPlanSpec(
                                                goal = result.goal.fitnessGoal,
                                                environment = result.trainingEnvironment,
                                                daysPerWeek = result.daysPerWeek,
                                                dietStyle = result.dietStyle,
                                                targets = result.targets
                                            )
                                        )
                                        app.rynpace.github.data.UnifiedPlanBuilder.applyToApp(
                                            repository = repository,
                                            preferencesRepository = preferencesRepository,
                                            plan = generatedPlan
                                        )
                                        notificationHelper.syncScheduledReminders(
                                            prefs.copy(
                                                hasCompletedOnboarding = true,
                                                hasConfiguredProfile = true,
                                                avatarGender = result.avatarGender,
                                                themeMode = result.themeMode,
                                                dynamicColorEnabled = result.dynamicColorEnabled,
                                                goalWeightKg = result.goalWeightKg
                                            )
                                        )
                                    }
                                    CoreMetricWidgetProvider.requestWidgetUpdate(applicationContext)
                                }
                            }
                        )
                    } else {
                        LaunchedEffect(
                            prefs.notificationsEnabled,
                            prefs.workoutReminderEnabled,
                            prefs.workoutReminderHour,
                            prefs.hydrationReminderEnabled,
                            prefs.mealReminderEnabled,
                            prefs.customRemindersJson, prefs.privacy, prefs.privacyLockEnabled, prefs.hideWeightGoal
                        ) {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                notificationHelper.syncScheduledReminders(prefs)
                            }
                            CoreMetricWidgetProvider.requestWidgetUpdate(applicationContext)
                        }

                        val widgetAction by widgetLaunch.pendingRequest.collectAsStateWithLifecycle()
                        val sharedAiReply by pendingSharedAiReply.collectAsStateWithLifecycle()
                        val reminderTap by pendingReminderTap.collectAsStateWithLifecycle()
                        val showHcRationaleFromIntent by pendingHealthConnectRationale.collectAsStateWithLifecycle()
                        CoreMetricAppShell(
                        firstAction = firstAction,
                        clearFirstAction = { firstAction = app.rynpace.github.ui.settings.FirstAction.EXPLORE },
                            repository = repository,
                            prefs = prefs,
                            prefsRepo = preferencesRepository,
                            notificationHelper = notificationHelper,
                            vibrationAlertHelper = vibrationAlertHelper,
                            voiceCueHelper = voiceCueHelper,
                            stepSensorManager = stepSensorManager,
                            healthConnectManager = healthConnectManager,
                            aiVaultRepository = aiVaultRepository,
                            aiProviderClient = aiProviderClient,
                            externalMcpClient = externalMcpClient,
                            localMcpRestBridgeServer = localMcpRestBridgeServer,
                            agentApprovalCoordinator = agentApprovalCoordinator,
                            aiCoachOrchestrator = aiCoachOrchestrator,
                            widgetLaunchAction = widgetAction?.action,
                            onWidgetLaunchActionConsumed = { widgetLaunch.consumeIfReady(isAppLocked = false) },
                            incomingSharedAiReply = sharedAiReply,
                            onIncomingSharedAiReplyConsumed = { pendingSharedAiReply.value = null },
                            incomingReminderTap = reminderTap,
                            onIncomingReminderTapConsumed = { pendingReminderTap.value = null },
                            incomingShowHealthConnectRationale = showHcRationaleFromIntent,
                            onIncomingHealthConnectRationaleConsumed = { pendingHealthConnectRationale.value = false },
                            onRefreshWidget = { CoreMetricWidgetProvider.requestWidgetUpdate(applicationContext) }
                        )
                    }
                    // Also allow Health Connect rationale intent to be displayed even before onboarding finishes (#127)
                    val rationaleWhileOnboarding by pendingHealthConnectRationale.collectAsStateWithLifecycle()
                    if (prefs != null && !prefs.hasCompletedOnboarding && rationaleWhileOnboarding) {
                        HealthConnectPermissionsRationaleDialog(
                            onDismiss = { pendingHealthConnectRationale.value = false }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CoreMetricAppShell(
    firstAction: app.rynpace.github.ui.settings.FirstAction,
    clearFirstAction: () -> Unit,
    repository: CoreMetricRepository,
    prefs: UserPreferences,
    prefsRepo: UserPreferencesRepository,
    notificationHelper: NotificationHelper,
    vibrationAlertHelper: VibrationAlertHelper,
    voiceCueHelper: VoiceCueHelper,
    stepSensorManager: StepSensorManager,
    healthConnectManager: HealthConnectManager,
    aiVaultRepository: AiVaultRepository,
    aiProviderClient: UnifiedAiProviderClient,
    externalMcpClient: ExternalMcpClient,
    localMcpRestBridgeServer: LocalMcpRestBridgeServer,
    agentApprovalCoordinator: AgentApprovalCoordinator,
    aiCoachOrchestrator: AiCoachOrchestrator,
    widgetLaunchAction: String?,
    onWidgetLaunchActionConsumed: () -> Unit,
    incomingSharedAiReply: String? = null,
    onIncomingSharedAiReplyConsumed: () -> Unit = {},
    incomingReminderTap: ReminderTapPayload? = null,
    onIncomingReminderTapConsumed: () -> Unit = {},
    incomingShowHealthConnectRationale: Boolean = false,
    onIncomingHealthConnectRationaleConsumed: () -> Unit = {},
    onRefreshWidget: () -> Unit
) {
    var isAppUnlocked by rememberSaveable { mutableStateOf(false) }
    var isViewingProtectedScreen by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val appContextForEffects = androidx.compose.ui.platform.LocalContext.current
    val appContextForEffectsLabels = androidx.compose.ui.platform.LocalResources.current
    val hostWindow = remember(appContextForEffects) {
        (appContextForEffects as? android.app.Activity)?.window
    }
    val hasPrivacyPin = prefs.privacyPinHash.isNotBlank()
    val isCurrentlyLocked = prefs.privacyLockEnabled && hasPrivacyPin && !isAppUnlocked

    val shouldProtectWindow = app.rynpace.github.data.platform.PrivacyScreenProtectionPolicy.shouldApplySecureWindowFlag(
        privacyLockEnabled = prefs.privacyLockEnabled,
        hasPrivacyPin = hasPrivacyPin,
        isAppLocked = isCurrentlyLocked,
        isViewingProtectedScreen = isViewingProtectedScreen
    )
    LaunchedEffect(hostWindow, shouldProtectWindow) {
        app.rynpace.github.data.platform.PrivacyScreenProtectionPolicy.applyWindowProtection(
            window = hostWindow,
            protect = shouldProtectWindow
        )
    }
    DisposableEffect(hostWindow) {
        onDispose {
            app.rynpace.github.data.platform.PrivacyScreenProtectionPolicy.applyWindowProtection(
                window = hostWindow,
                protect = false
            )
        }
    }

    // Re-lock immediately when app is backgrounded so Privacy Lock protects sensitive data
    DisposableEffect(lifecycleOwner, prefs.privacyLockEnabled, prefs.privacyPinHash) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && prefs.privacyLockEnabled && prefs.privacyPinHash.isNotBlank()) {
                isAppUnlocked = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Register before the lock branch so Android can deliver picker results while the
    // protected subtree is absent. Only Settings, after unlock, may claim a result.
    val dataTransferViewModel: DataTransferViewModel = viewModel()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val settingsDocuments = rememberSettingsDocuments(dataTransferViewModel) { showSettings = true }
    if (isCurrentlyLocked) {
        val unlockScope = rememberCoroutineScope()
        PrivacyLockOverlay(
            expectedPinHash = prefs.privacyPinHash,
            onUnlocked = { isAppUnlocked = true },
            onResetPinWithDeviceAuth = { newPin ->
                unlockScope.launch {
                    prefsRepo.setPrivacyPin(newPin, enableLock = true)
                    isAppUnlocked = true
                }
            }
        )
        return
    }

    val workoutViewModel: WorkoutViewModel = viewModel(factory = WorkoutViewModel.factory(repository, prefsRepo))
    val nutritionViewModel: NutritionViewModel = viewModel(factory = NutritionViewModel.factory(repository, prefsRepo))
    val wellnessViewModel: WellnessViewModel = viewModel(
        factory = WellnessViewModel.factory(repository, stepSensorManager, healthConnectManager, prefsRepo)
    )
    val progressViewModel: ProgressViewModel = viewModel(factory = ProgressViewModel.factory(repository))
    val familyViewModel: FamilyViewModel = viewModel(factory = FamilyViewModel.factory(repository))
    aiProviderClient.transferReview?.let { app.rynpace.github.ui.ai.AiTransferReviewHost(it) }
    val aiCoachViewModel: AiCoachViewModel = viewModel(
        factory = AiCoachViewModel.factory(
            vaultRepository = aiVaultRepository,
            providerClient = aiProviderClient,
            externalMcpClient = externalMcpClient,
            bridgeServer = localMcpRestBridgeServer,
            approvalCoordinator = agentApprovalCoordinator,
            orchestrator = aiCoachOrchestrator
        )
    )

    // Refresh calendar date across Today, Fuel, and Stats whenever the app resumes or timezone/date changes (#163)
    DisposableEffect(lifecycleOwner, appContextForEffects) {
        val refreshAllDates = {
            wellnessViewModel.refreshDateIfChanged()
            nutritionViewModel.refreshDateIfChanged()
            progressViewModel.refreshDateIfChanged()
        }
        val dateObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshAllDates()
            }
        }
        val timeChangeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                refreshAllDates()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        lifecycleOwner.lifecycle.addObserver(dateObserver)
        runCatching {
            ContextCompat.registerReceiver(
                appContextForEffects,
                timeChangeReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(dateObserver)
            runCatching { appContextForEffects.unregisterReceiver(timeChangeReceiver) }
        }
    }

    val activeWorkout by workoutViewModel.activeWorkout.collectAsStateWithLifecycle()
    val muscleRecovery by workoutViewModel.muscleRecovery.collectAsStateWithLifecycle()
    val tracking by rememberShellTracking(nutritionViewModel.uiState, wellnessViewModel.uiState)
    val aiVaultState by aiCoachViewModel.vaultState.collectAsStateWithLifecycle()
    val aiUiState by aiCoachViewModel.uiState.collectAsStateWithLifecycle()
    val bridgeRuntime by aiCoachViewModel.bridgeRuntime.collectAsStateWithLifecycle()
    val pendingWrites by aiCoachViewModel.pendingWrites.collectAsStateWithLifecycle()

    LaunchedEffect(bridgeRuntime.isRunning, bridgeRuntime.mcpEndpointUrl) {
        if (bridgeRuntime.isRunning) {
            CoreMetricBridgeService.start(appContextForEffects, bridgeRuntime.mcpEndpointUrl)
        } else {
            CoreMetricBridgeService.stop(appContextForEffects)
        }
    }

    var selectedTab by rememberSaveable { mutableStateOf(CoreMetricTab.TODAY) }
    var familyProfileOrigin by rememberSaveable { mutableStateOf<CoreMetricTab?>(null) }
    var planDate by rememberSaveable { mutableStateOf<String?>(null) }
    var requestedTrainDate by rememberSaveable { mutableStateOf<String?>(null) }
    val savedPlans by workoutViewModel.routines.collectAsStateWithLifecycle()
    val trainingLog by workoutViewModel.sessions.collectAsStateWithLifecycle()
    LaunchedEffect(selectedTab) {
        if (selectedTab != CoreMetricTab.TRAIN) workoutViewModel.leaveEmptyEditor()
        if (selectedTab != CoreMetricTab.FAMILY) familyProfileOrigin = null
    }
    val availableTabs = remember(prefs.showFamilyTab) {
        CoreMetricTab.entries.filter { prefs.showFamilyTab || it != CoreMetricTab.FAMILY }
    }
    LaunchedEffect(availableTabs, selectedTab) {
        if (selectedTab !in availableTabs && selectedTab != CoreMetricTab.FAMILY) selectedTab = CoreMetricTab.TODAY
    }
    val tabState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val settingsState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var openDiarySearch by rememberSaveable { mutableStateOf(false) }
    var quickEntry by rememberSaveable { mutableStateOf<CoreMetricTab?>(null) }
    var startCheckIn by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(firstAction) {
        when (firstAction) {
            app.rynpace.github.ui.settings.FirstAction.CHECK_IN -> {
                selectedTab = CoreMetricTab.TODAY
                startCheckIn = true
            }
            app.rynpace.github.ui.settings.FirstAction.MEAL -> {
                selectedTab = CoreMetricTab.FUEL
                openDiarySearch = true
            }
            app.rynpace.github.ui.settings.FirstAction.WORKOUT -> {
                selectedTab = CoreMetricTab.TRAIN
                if (!workoutViewModel.activeWorkout.value.isActive) workoutViewModel.startEmptySession()
            }
            else -> return@LaunchedEffect
        }
        clearFirstAction()
    }
    var showAiHubTab by rememberSaveable { mutableStateOf<Int?>(null) }
    var showQuickLogSheet by rememberSaveable { mutableStateOf(false) }
    var fuelMealSlot by rememberSaveable { mutableStateOf<MealSlot?>(null) }
    var fuelMealDay by rememberSaveable { mutableStateOf<String?>(null) }
    var showAiMealSheet by rememberSaveable { mutableStateOf(false) }
    var showAiMealPlanSheet by rememberSaveable { mutableStateOf(false) }
    var showAiWorkoutSheet by rememberSaveable { mutableStateOf(false) }
    var showAiSplitSheet by rememberSaveable { mutableStateOf(false) }
    var showHealthConnectRationaleDialog by rememberSaveable { mutableStateOf(false) }
    val pendingTransferReview = aiProviderClient.transferReview?.pending?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(
        selectedTab,
        showAiHubTab,
        showSettings,
        showAiMealSheet,
        showAiMealPlanSheet,
        showAiWorkoutSheet,
        showAiSplitSheet,
        pendingTransferReview
    ) {
        isViewingProtectedScreen = showSettings ||
            selectedTab == CoreMetricTab.STATS ||
            showAiHubTab != null ||
            showAiMealSheet ||
            showAiMealPlanSheet ||
            showAiWorkoutSheet ||
            showAiSplitSheet ||
            pendingTransferReview != null
    }
    val entries: EntryRequests = viewModel()
    var activeReminderRoute by entries::confirmation
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val waterAmount = prefs.lastWaterMl.takeIf { it > 0 } ?: if (prefs.waterUnit == WaterUnit.OZ) 237 else 250
    fun recordWater(ml: Int) {
        if (ml !in 1..5000) return
        scope.launch {
            val row = try {
                repository.addWaterForUndo(CoreMetricDomain.todayDateKey(), ml)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showMessage(appContextForEffectsLabels.getString(R.string.ux_water_error))
                return@launch
            }
            onRefreshWidget()
            launch { prefsRepo.setLastWater(ml) }
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                appContextForEffectsLabels.getString(R.string.rp_logged, UnitFormatters.formatWater(ml, prefs.waterUnit)),
                actionLabel = appContextForEffectsLabels.getString(R.string.ux_undo),
                duration = androidx.compose.material3.SnackbarDuration.Long
            )
            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                repository.undoWater(row)
                onRefreshWidget()
            }
        }
    }

    LaunchedEffect(incomingShowHealthConnectRationale) {
        if (incomingShowHealthConnectRationale) {
            showHealthConnectRationaleDialog = true
            onIncomingHealthConnectRationaleConsumed()
        }
    }

    LaunchedEffect(incomingReminderTap?.eventToken) {
        val tap = incomingReminderTap ?: return@LaunchedEffect
        val resolved = ReminderTapRouter.resolve(
            payload = tap,
            customReminders = prefs.customReminders,
            habits = wellnessViewModel.uiState.value.habits
        )
        showSettings = false
        showAiHubTab = null
        selectedTab = resolved.targetTab
        if (resolved.showConfirmationDialog) {
            activeReminderRoute = resolved
        } else {
            showMessage(resolved.bannerMessage)
        }
        onIncomingReminderTapConsumed()
    }

    LaunchedEffect(widgetLaunchAction) {
        when (widgetLaunchAction) {
            CoreMetricWidgetProvider.LAUNCH_ACTION_WATER -> {
                showSettings = false
                showAiHubTab = null
                selectedTab = CoreMetricTab.TODAY
                showQuickLogSheet = true
                onWidgetLaunchActionConsumed()
            }
            CoreMetricWidgetProvider.LAUNCH_ACTION_AI_MEAL -> {
                showSettings = false
                showAiHubTab = null
                selectedTab = CoreMetricTab.FUEL
                fuelMealDay = null
                showAiMealSheet = true
                onWidgetLaunchActionConsumed()
            }
            CoreMetricWidgetProvider.LAUNCH_ACTION_TRAIN -> {
                showSettings = false
                showAiHubTab = null
                selectedTab = CoreMetricTab.TRAIN
                onWidgetLaunchActionConsumed()
            }
        }
    }

    LaunchedEffect(incomingSharedAiReply) {
        val shared = incomingSharedAiReply
        if (!shared.isNullOrBlank()) {
            showSettings = false
            showAiHubTab = 0
            aiCoachViewModel.receiveSharedAiReply(shared)
            onIncomingSharedAiReplyConsumed()
        }
    }

    // App-shell workout timer event collectors stay active across all tabs, settings, and modals (#98, #99)
    var timerSheetVisible by remember { mutableStateOf(false) }
    val latestPrefs by rememberUpdatedState(prefs)
    val appLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(appLifecycleOwner, workoutViewModel, wellnessViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> wellnessViewModel.setHardwareStepTrackingActive(true)
                Lifecycle.Event.ON_RESUME -> workoutViewModel.syncTimersNow()
                Lifecycle.Event.ON_STOP -> {
                    wellnessViewModel.setHardwareStepTrackingActive(false)
                    scope.launch { workoutViewModel.flushDraftNow() }
                }
                else -> Unit
            }
        }
        appLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            wellnessViewModel.setHardwareStepTrackingActive(false)
            appLifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(workoutViewModel) {
        launch {
            workoutViewModel.restCompletedEvents.collect { exerciseName ->
                app.rynpace.github.data.platform.LiveRestTimerNotifier.cancel(appContextForEffects)
                val p = latestPrefs
                deliverTimerAlerts(p, notificationHelper::hasNotificationPermission,
                    vibrate = { vibrationAlertHelper.vibrateRestComplete() },
                    speak = {
                        voiceCueHelper.speak(if (exerciseName.isNullOrBlank()) appContextForEffectsLabels.getString(R.string.timer_next_set)
                            else appContextForEffectsLabels.getString(R.string.timer_next_exercise, exerciseName))
                    },
                    notify = { notificationHelper.sendRestCompleteNotification(exerciseName) }
                )
            }
        }
        launch {
            app.rynpace.github.data.platform.RestTimerNotificationBus.commands.collect { cmd ->
                when (cmd) {
                    app.rynpace.github.data.platform.RestTimerNotificationCommand.ADD_30S ->
                        workoutViewModel.adjustRestTimer(30)
                    app.rynpace.github.data.platform.RestTimerNotificationCommand.SKIP ->
                        workoutViewModel.stopRestTimer()
                }
            }
        }
        launch {
            var lastWasActive = false
            var lastPaused = false
            var lastTotal = 0
            var lastLabel: String? = null
            var lastSec = 0
            workoutViewModel.restTimer.collect { state ->
                if (!state.isActive || state.completed) {
                    if (lastWasActive) {
                        app.rynpace.github.data.platform.LiveRestTimerNotifier.cancel(appContextForEffects)
                    }
                    lastWasActive = false
                    lastPaused = false
                    lastTotal = 0
                    lastLabel = null
                    lastSec = 0
                } else {
                    val jumped = kotlin.math.abs(state.secondsLeft - lastSec) > 2
                    val stateChanged = !lastWasActive ||
                        state.isPaused != lastPaused ||
                        state.totalSeconds != lastTotal ||
                        state.exerciseLabel != lastLabel ||
                        jumped
                    if (stateChanged) {
                        app.rynpace.github.data.platform.LiveRestTimerNotifier.showOrUpdate(
                            context = appContextForEffects,
                            secondsLeft = state.secondsLeft,
                            exerciseName = state.exerciseLabel,
                            isPaused = state.isPaused,
                        )
                    }
                    lastWasActive = true
                    lastPaused = state.isPaused
                    lastTotal = state.totalSeconds
                    lastLabel = state.exerciseLabel
                    lastSec = state.secondsLeft
                }
            }
        }
        launch {
            workoutViewModel.restCountdownTickEvents.collect { sec ->
                val p = latestPrefs
                if (p.restVibrationEnabled) {
                    runCatching { vibrationAlertHelper.vibrateCountdownTick() }
                }
                if (p.voiceCuesEnabled) {
                    runCatching { voiceCueHelper.speak("$sec") }
                }
            }
        }
        launch {
            workoutViewModel.hiitCompletedEvents.collect { presetName ->
                val p = latestPrefs
                deliverTimerAlerts(p, notificationHelper::hasNotificationPermission,
                    vibrate = { vibrationAlertHelper.vibrateRestComplete() },
                    speak = { voiceCueHelper.speak(appContextForEffectsLabels.getString(R.string.timer_interval_voice, presetName)) },
                    notify = { notificationHelper.sendHiitCompleteNotification(presetName) }
                )
                showMessage("$presetName interval workout complete!")
            }
        }
        launch {
            workoutViewModel.intervalVoiceCueEvents.collect { cueText ->
                if (latestPrefs.voiceCuesEnabled) {
                    voiceCueHelper.speak(cueText)
                }
            }
        }
        launch {
            workoutViewModel.intervalPhaseHapticEvents.collect {
                if (latestPrefs.restVibrationEnabled) {
                    vibrationAlertHelper.vibrateIntervalMilestone()
                }
            }
        }
        launch {
            workoutViewModel.stopwatchMilestoneEvents.collect { elapsedSec ->
                val p = latestPrefs
                if (p.restVibrationEnabled) {
                    vibrationAlertHelper.vibrateIntervalMilestone()
                }
                if (p.voiceCuesEnabled) {
                    voiceCueHelper.speak("$elapsedSec seconds")
                }
                val mins = elapsedSec / 60
                val secs = elapsedSec % 60
                showMessage("Stopwatch milestone: ${String.format(java.util.Locale.US, "%d:%02d", mins, secs)} reached")
            }
        }
    }

    val aiHubController = remember(
        aiVaultState.activeProfile?.name,
        pendingWrites.size,
        bridgeRuntime.isRunning
    ) {
        AiHubController(
            activeModelLabel = aiVaultState.activeProfile?.name,
            pendingApprovalCount = pendingWrites.size,
            isBridgeRunning = bridgeRuntime.isRunning,
            onOpenAiHub = { tabIndex ->
                // Keep the Settings origin until the user backs out of it.
                showAiHubTab = tabIndex.coerceIn(0, 3)
            },
            onOpenMealLogger = {
                fuelMealDay = nutritionViewModel.uiState.value.dateKey
                fuelMealSlot = nutritionViewModel.aiSlot
                showAiMealSheet = true
            },
            onOpenMealPlanBuilder = { showAiMealPlanSheet = true },
            onOpenWorkoutLogger = { showAiWorkoutSheet = true },
            onOpenSplitArchitect = { showAiSplitSheet = true }
        )
    }

    // Keep the same completion host mounted when opening Settings or AI Coach.
    RestCompletionHost(workoutViewModel.restTimer, timerSheetVisible, workoutViewModel::acknowledgeRest) {
    CompositionLocalProvider(LocalAiHubController provides aiHubController) {
        if (showAiHubTab != null) {
            AiHubScreen(
                viewModel = aiCoachViewModel,
                prefs = prefs,
                initialTab = showAiHubTab ?: 0,
                onBack = { showAiHubTab = null }
            )
            return@CompositionLocalProvider
        }

        if (showSettings) {
            val appContext = androidx.compose.ui.platform.LocalContext.current
            val appContextLabels = androidx.compose.ui.platform.LocalResources.current

            val safeHealthConnectContract = remember { SafeHealthConnectPermissionContract() }
            val settingsHealthConnectLauncher = rememberLauncherForActivityResult(
                contract = safeHealthConnectContract
            ) { grantedPermissions ->
                wellnessViewModel.onHealthConnectPermissionsResult(grantedPermissions)
            }
            val pendingRevocation by healthConnectManager.revocationPending.collectAsStateWithLifecycle()
            val hcStatusText = when (tracking.healthConnectAvailability) {
                HealthConnectAvailability.UNAVAILABLE ->
                    appContextLabels.getString(R.string.health_manual_tracking_active)
                HealthConnectAvailability.UPDATE_REQUIRED ->
                    appContextLabels.getString(R.string.settings_ui_health_connect_provider_update_required_before)
                HealthConnectAvailability.AVAILABLE -> when {
                    tracking.healthConnectPermissionsGranted ->
                        appContextLabels.getString(R.string.settings_ui_connected_source, appContextLabels.getString(prefs.healthConnectSourcePriority.labelRes()))
                    tracking.healthConnectGrantedCount > 0 ->
                        appContextLabels.getString(R.string.settings_ui_partial_access, tracking.healthConnectGrantedCount, tracking.healthConnectTotalPermissions)
                    else ->
                        appContextLabels.getString(R.string.settings_ui_connect_garmin_samsung_oura_google_fit)
                }
            }
            settingsState.SaveableStateProvider("settings") {
            var editKit by rememberSaveable { mutableStateOf(false) }
            if (editKit) app.rynpace.github.ui.workout.TrainingSwaps(
                null, null, prefs, workoutViewModel, emptyList(), emptyList()
            ) { editKit = false }
            SettingsScreen(
                onFamily = {
                        familyProfileOrigin = selectedTab
                        showSettings = false
                        selectedTab = CoreMetricTab.FAMILY
                    },
                    onTrainingKit = { editKit = true },
                documentPicker = settingsDocuments,
                connectedServices = aiVaultState,
                onDisconnect = { service ->
                    aiProviderClient.transferReview?.cancel()
                    when (service) {
                        ConnectedService.Health -> healthConnectManager.revokeAccess()
                        ConnectedService.Bridge -> {
                            aiVaultRepository.saveBridgeConfig(app.rynpace.github.data.ai.LocalBridgeConfig())
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                localMcpRestBridgeServer.stop()
                            }
                            app.rynpace.github.data.ai.CoreMetricBridgeService.stop(appContext)
                        }
                        is ConnectedService.Model -> aiVaultRepository.deleteProviderProfile(service.id)
                        is ConnectedService.Tool -> aiVaultRepository.deleteExternalMcpServer(service.id)
                    }
                },
                prefs = prefs,
                prefsRepo = prefsRepo,
                notificationHelper = notificationHelper,
                nutritionProfile = tracking.profile,
                hasSavedTargets = tracking.hasConfiguredTargets,
                stepGoal = tracking.stepGoal,
                onSaveNutritionTargets = { kcal, p, c, f, waterMl ->
                    nutritionViewModel.updateCustomTargets(kcal, p, c, f, waterMl)
                    onRefreshWidget()
                },
                onApplyCalculatorTargets = { w, h, age, sex, act, goal, p, c, f ->
                    nutritionViewModel.saveCalculatorProfile(w, h, age, sex, act, goal, p, c, f)
                    onRefreshWidget()
                },
                onSaveStepGoal = { goal ->
                    wellnessViewModel.updateStepGoal(goal)
                    onRefreshWidget()
                },
                onExportBackupJson = {
                    runCatching { BackupRestoreManager.exportFullBackupJson(repository.database, appContext) }
                },
                onRestoreBackupJson = { json, allowEmpty ->
                    runCatching {
                        val summary = BackupRestoreManager.restoreFullBackupJson(
                            db = repository.database,
                            jsonString = json,
                            context = appContext,
                            allowEmptyBackup = allowEmpty
                        )
                        onRefreshWidget()
                        summary
                    }
                },
                onImportFamilyPackJson = { packJson ->
                    runCatching {
                        val groupName = BackupRestoreManager.importFamilyGroupPackJson(
                            db = repository.database,
                            jsonString = packJson
                        )
                        onRefreshWidget()
                        groupName
                    }
                },
                onBuildCsvExport = { scopeOption ->
                    progressViewModel.buildCsvExport(scopeOption)
                },
                onPreviewWorkoutsCsv = { csv ->
                    withContext(Dispatchers.Default) {
                        app.rynpace.github.data.FitnessMigrationImporter.previewWorkoutsCsvDuplicates(repository, csv)
                    }
                },
                onPreviewNutritionCsv = { csv ->
                    withContext(Dispatchers.Default) {
                        app.rynpace.github.data.FitnessMigrationImporter.previewNutritionCsvDuplicates(repository, csv)
                    }
                },
                onImportWorkoutsCsv = { csv, handling ->
                    val res = withContext(Dispatchers.Default) {
                        app.rynpace.github.data.FitnessMigrationImporter.importWorkoutsCsv(
                            repository = repository,
                            csvText = csv,
                            duplicateHandling = handling
                        )
                    }
                    if (res.isSuccess) onRefreshWidget()
                    res
                },
                onImportNutritionCsv = { csv, handling ->
                    val res = withContext(Dispatchers.Default) {
                        app.rynpace.github.data.FitnessMigrationImporter.importNutritionCsv(
                            repository = repository,
                            csvText = csv,
                            duplicateHandling = handling
                        )
                    }
                    if (res.isSuccess) onRefreshWidget()
                    res
                },
                onInspectLocalBackupSnapshot = {
                    withContext(Dispatchers.IO) {
                        BackupRestoreManager.inspectLocalDataSnapshot(repository.database)
                    }
                },
                onPreviewWorkoutsCsvTyped = { csv, mapping, weightUnit, dateOrder ->
                    withContext(Dispatchers.Default) {
                        app.rynpace.github.data.FitnessMigrationImporter.previewWorkoutsCsvTyped(
                            repository = repository,
                            csvText = csv,
                            mappingOverride = mapping,
                            weightUnitAssumption = weightUnit,
                            dateOrder = dateOrder
                        )
                    }
                },
                onPreviewNutritionCsvTyped = { csv, mapping, dateOrder ->
                    withContext(Dispatchers.Default) {
                        app.rynpace.github.data.FitnessMigrationImporter.previewNutritionCsvTyped(
                            repository = repository,
                            csvText = csv,
                            mappingOverride = mapping,
                            dateOrder = dateOrder
                        )
                    }
                },
                onCommitTypedCsvPreview = { typedPreview, handling ->
                    val res = withContext(Dispatchers.Default) {
                        app.rynpace.github.data.FitnessMigrationImporter.commitTypedPreview(
                            repository = repository,
                            preview = typedPreview,
                            duplicateHandling = handling
                        )
                    }
                    if (res.isSuccess) onRefreshWidget()
                    res
                },
                transferCoordinator = dataTransferViewModel,
                healthDisconnectPending = pendingRevocation,
                healthConnectStatusLabel = if (pendingRevocation) appContextLabels.getString(R.string.privacy_health_pending) else hcStatusText,
                healthConnectAvailability = tracking.healthConnectAvailability,
                isHealthConnectConnected = tracking.healthConnectPermissionsGranted,
                healthConnectGrantedCount = tracking.healthConnectGrantedCount,
                healthConnectTotalPermissions = tracking.healthConnectTotalPermissions,
                isSyncingHealthConnect = tracking.isSyncingHealthConnect,
                healthConnectFeedback = tracking.healthConnectFeedback,
                snapshot = tracking.snapshot,
                testSync = { healthConnectManager.readTodaySnapshot(prefs.healthConnectSourcePriority.packageHint) },
                onRefreshHealthConnectStatus = wellnessViewModel::refreshHealthConnectStatus,
                onConnectHealthConnect = {
                    val liveAvailability = wellnessViewModel.healthConnectManager.checkAvailability()
                    val perms = wellnessViewModel.healthConnectManager.permissionsForConnect(includeWrite = false)
                    when {
                        liveAvailability != HealthConnectAvailability.AVAILABLE -> {
                            wellnessViewModel.reportHealthConnectUnavailable(liveAvailability)
                        }
                        !safeHealthConnectContract.canResolvePermissionActivity(appContext, perms) -> {
                            wellnessViewModel.reportHealthConnectUnavailable(
                                availability = HealthConnectAvailability.AVAILABLE,
                                customDetail = app.rynpace.github.ui.wellness.WellnessNotice.Label(R.string.wellness_no_health_connect_permission_handler_was)
                            )
                        }
                        else -> {
                            val launchResult = runCatching {
                                settingsHealthConnectLauncher.launch(perms)
                            }
                            if (launchResult.isFailure) {
                                wellnessViewModel.reportHealthConnectUnavailable(
                                    availability = HealthConnectAvailability.AVAILABLE,
                                    customDetail = app.rynpace.github.ui.wellness.WellnessNotice.Label(R.string.wellness_could_not_launch_health_connect_permissions)
                                )
                            }
                        }
                    }
                },
                onSyncHealthConnect = {
                    wellnessViewModel.syncFromHealthConnect(prefs.healthConnectSourcePriority.packageHint)
                },
                onPushHealthConnect = {
                    val writePerms = wellnessViewModel.healthConnectManager.writePermissions
                    if (tracking.healthConnectGrantedCount < tracking.healthConnectTotalPermissions &&
                        writePerms.isNotEmpty() &&
                        safeHealthConnectContract.canResolvePermissionActivity(appContext, writePerms)
                    ) {
                        val launched = runCatching { settingsHealthConnectLauncher.launch(writePerms) }
                        if (launched.isFailure) {
                            wellnessViewModel.pushTodayToHealthConnect()
                        }
                    } else {
                        wellnessViewModel.pushTodayToHealthConnect()
                    }
                },
                onShowHealthConnectRationale = { showHealthConnectRationaleDialog = true },
                onBack = {
                    settingsState.removeState("settings")
                    showSettings = false
                }
            )
            }
            if (showHealthConnectRationaleDialog) {
                HealthConnectPermissionsRationaleDialog(
                    onDismiss = { showHealthConnectRationaleDialog = false },
                    onOpenHealthConnectSettings = {
                        showHealthConnectRationaleDialog = false
                        runCatching {
                            appContext.startActivity(HealthConnectManager.createManageSettingsIntent(appContext))
                        }
                    }
                )
            }
            return@CompositionLocalProvider
        }

        BackHandler(enabled = selectedTab != CoreMetricTab.TODAY) {
            val origin = familyProfileOrigin
            if (selectedTab == CoreMetricTab.FAMILY && origin != null) {
                familyProfileOrigin = null
                selectedTab = origin
                // Reuse the saved directory, including its search query and scroll position.
                showSettings = true
            } else {
                selectedTab = CoreMetricTab.TODAY
            }
        }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                val restTimer by workoutViewModel.restTimer.collectAsStateWithLifecycle()
                var liveWorkoutClock by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(
                    activeWorkout.isActive,
                    activeWorkout.startedAtMs,
                    activeWorkout.accumulatedActiveMs,
                    activeWorkout.activeSegmentRealtimeMs,
                    activeWorkout.isPaused,
                    selectedTab
                ) {
                    if (!activeWorkout.isActive || selectedTab == CoreMetricTab.TRAIN) {
                        liveWorkoutClock = null
                    } else {
                        while (true) {
                            val seg = activeWorkout.activeSegmentRealtimeMs
                            val totalMs = if (activeWorkout.isPaused || seg == null) {
                                activeWorkout.accumulatedActiveMs.takeIf { it > 0L }
                                    ?: (System.currentTimeMillis() - activeWorkout.startedAtMs).coerceAtLeast(0L)
                            } else {
                                activeWorkout.accumulatedActiveMs + (android.os.SystemClock.elapsedRealtime() - seg).coerceAtLeast(0L)
                            }
                            val elapsedSec = (totalMs / 1000L).toInt().coerceAtLeast(0)
                            val mins = elapsedSec / 60
                            val secs = elapsedSec % 60
                            liveWorkoutClock = "%d:%02d".format(mins, secs)
                            if (activeWorkout.isPaused) break
                            kotlinx.coroutines.delay(1000L)
                        }
                    }
                }
                val dockHaptic = androidx.compose.ui.platform.LocalHapticFeedback.current
                val reducedMotion = app.rynpace.github.ui.theme.RynpaceTheme.reducedMotion
                val overlayEnter = if (reducedMotion) {
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(0))
                } else {
                    androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(220)) { it / 2 } +
                        androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(200))
                }
                val overlayExit = if (reducedMotion) {
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(0))
                } else {
                    androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(180)) { it / 2 } +
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160))
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = liveWorkoutClock != null && selectedTab != CoreMetricTab.TRAIN,
                        enter = overlayEnter,
                        exit = overlayExit
                    ) {
                        Surface(
                            onClick = {
                                dockHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                selectedTab = CoreMetricTab.TRAIN
                            },
                            color = Color(0xFFF59E0B),
                            contentColor = Color(0xFF1A1100),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .tactilePress(0.97f)
                                .testTag("live_workout_resume_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.FitnessCenter, null, Modifier.size(16.dp))
                                    Text(
                                        text = if (activeWorkout.isPaused) "${activeWorkout.title} · Paused" else activeWorkout.title,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${liveWorkoutClock.orEmpty()} · ${stringResource(R.string.dock_resume_workout)}",
                                    style = MaterialTheme.typography.labelMedium.tabularNums().copy(fontWeight = FontWeight.Black),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = selectedTab != CoreMetricTab.TRAIN && (restTimer.isActive || restTimer.completed),
                        enter = overlayEnter,
                        exit = overlayExit
                    ) {
                        app.rynpace.github.ui.components.DockedRestTimerPill(
                            restState = restTimer,
                            onAdjustSeconds = { delta ->
                                dockHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                workoutViewModel.adjustRestTimer(delta)
                            },
                            onTogglePause = {
                                dockHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                workoutViewModel.togglePauseRestTimer()
                            },
                            onDismiss = {
                                dockHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                if (restTimer.completed) workoutViewModel.acknowledgeRest()
                                workoutViewModel.stopRestTimer()
                            },
                            onOpenFullTimer = {
                                dockHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                selectedTab = CoreMetricTab.TRAIN
                            }
                        )
                    }
                    if (!useNavRail) {
                        RynpaceDock(
                            tabs = availableTabs,
                            selected = selectedTab,
                            showQuickLog = true,
                            activeWorkoutClock = null,
                            onSelect = { tab ->
                                if (tab != selectedTab) {
                                    dockHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                }
                                if (tab == CoreMetricTab.TRAIN && selectedTab == CoreMetricTab.TODAY) requestedTrainDate = planDate
                                selectedTab = tab
                            },
                            onQuickLog = {
                                dockHaptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                showQuickLogSheet = true
                            }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        // The surrounding Row already consumes Scaffold's safe drawing insets.
                        windowInsets = WindowInsets(0, 0, 0, 0)
                    ) {
                        // Keep Quick Log off the content, even on short displays with Family pinned.
                        Column(
                            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            availableTabs.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        if (tab == CoreMetricTab.TRAIN && selectedTab == CoreMetricTab.TODAY) requestedTrainDate = planDate
                                        selectedTab = tab
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = null
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("nav_${tab.route}")
                                )
                            }
                        }
                        FloatingActionButton(
                            onClick = { showQuickLogSheet = true },
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            elevation = FloatingActionButtonDefaults.elevation(
                                defaultElevation = 4.dp,
                                pressedElevation = 8.dp
                            ),
                            modifier = Modifier.size(48.dp).testTag("global_quick_log_fab")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.rynpace_quick_log),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    VerticalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }

                Box(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            (fadeIn(animationSpec = tween(180)) +
                                slideInVertically(animationSpec = tween(180)) { it / 28 })
                                .togetherWith(fadeOut(animationSpec = tween(120)))
                        },
                        label = "main_tab_transition"
                    ) { activeTab ->
                        tabState.SaveableStateProvider(activeTab.route) {
                            when (activeTab) {
                            CoreMetricTab.TODAY -> WellnessScreen(
                                viewModel = wellnessViewModel,
                                    requestCheckIn = startCheckIn,
                                    consumeCheckIn = { startCheckIn = false },
                                muscleRecovery = muscleRecovery,
                                prefs = prefs,
                                onOpenSettings = { showSettings = true },
                                onJumpToTrain = {
                            requestedTrainDate = planDate ?: CoreMetricDomain.todayDateKey()
                            selectedTab = CoreMetricTab.TRAIN
                        },
                        selectedPlanDay = planDate,
                        selectPlanDay = { planDate = it },
                        savedPlans = savedPlans,
                        hasTrainingHistory = trainingLog.isNotEmpty(),
                        quickWater = { recordWater(waterAmount) },
                        onStartPlan = { title, specs ->
                            workoutViewModel.startRoutineWorkout(title, specs, prefs.weightUnit)
                            selectedTab = CoreMetricTab.TRAIN
                        },
                                onJumpToFuel = {
                                    nutritionViewModel.resetToToday()
                                    selectedTab = CoreMetricTab.FUEL
                                },
                                onOpenDiaryDay = { date ->
                                    nutritionViewModel.selectDate(date)
                                    selectedTab = CoreMetricTab.FUEL
                                },
                                activeTrainingTitle = activeWorkout.title.takeIf { activeWorkout.isActive },
                                onLogMeal = {
                                    nutritionViewModel.resetToToday()
                                    openDiarySearch = true
                                    selectedTab = CoreMetricTab.FUEL
                                },
                                onShowMessage = showMessage,
                                aiWeeklyReviewText = aiUiState.weeklyAiReviewText,
                                isAnalyzingWeeklyAi = aiUiState.isAnalyzingWeekly,
                                aiWeeklyError = aiUiState.weeklyAiError,
                                onRunWeeklyAiReview = { aiCoachViewModel.runWeeklyDeepReview(prefs) },
                                onActivateStreakPause = { reason, untilDateKey ->
                                    scope.launch {
                                        prefsRepo.setStreakPause(reason, untilDateKey)
                                        showMessage("Recovery Pause active ($reason) through $untilDateKey — streak protected.")
                                    }
                                },
                                onClearStreakPause = {
                                    scope.launch {
                                        prefsRepo.clearStreakPause()
                                        showMessage("Recovery Pause ended — welcome back!")
                                    }
                                },
                                onEnableCycleMode = {
                                    scope.launch {
                                        prefsRepo.setCycleTracking(true, prefs.cycleLengthDays)
                                        showMessage("Cycle-Synced Training & Nutrition Mode enabled.")
                                    }
                                },
                                onUpdateTodayCardLayout = { orderCsv, hiddenCsv ->
                                    scope.launch {
                                        prefsRepo.setTodayCardLayout(orderCsv, hiddenCsv)
                                    }
                                },
                                onMarkDevicePermissionsPromptSeen = {
                                    scope.launch {
                                        prefsRepo.markDevicePermissionsPromptSeen()
                                    }
                                }
                            )
                            CoreMetricTab.TRAIN -> WorkoutScreen(
                                viewModel = workoutViewModel,
                                prefs = prefs,
                                onOpenSettings = { showSettings = true },
                                requestedDay = requestedTrainDate,
                        onDayRequestHandled = { requestedTrainDate = null },
                        onDaySelected = { planDate = it },
                        onTimerSheetVisibilityChanged = { timerSheetVisible = it },
                                onToggleRestVibration = { enabled ->
                                    scope.launch {
                                        prefsRepo.setRestVibrationEnabled(enabled)
                                        if (enabled) vibrationAlertHelper.vibrateTactileTap()
                                    }
                                },
                                onToggleVoiceCues = { enabled ->
                                    scope.launch {
                                        prefsRepo.setVoiceCuesEnabled(enabled)
                                        if (enabled) voiceCueHelper.speak("Voice cues enabled")
                                    }
                                },
                                onVibrateTap = {
                                    if (prefs.restVibrationEnabled) {
                                        vibrationAlertHelper.vibrateTactileTap()
                                    }
                                },
                                onShowMessage = showMessage
                            )
                            CoreMetricTab.FUEL -> {
                                val allWorkoutSessions by workoutViewModel.sessions.collectAsStateWithLifecycle()
                                NutritionScreen(
                                    openMealSearch = openDiarySearch && selectedTab == CoreMetricTab.FUEL,
                                    consumeMealSearch = { openDiarySearch = false },
                                    quickEntry = quickEntry == CoreMetricTab.FUEL && selectedTab == CoreMetricTab.FUEL,
                                    consumeQuickEntry = { quickEntry = null },
                                    viewModel = nutritionViewModel,
                                    prefs = prefs,
                                    onOpenSettings = { showSettings = true },
                                    onShowMessage = showMessage,
                                    barcodeAiBarcode = aiUiState.barcodeAiBarcode,
                                    isAnalyzingBarcodeAi = aiUiState.isAnalyzingBarcode,
                                    barcodeAiAdvice = aiUiState.barcodeAiAdvice,
                                    barcodeAiError = aiUiState.barcodeAiError,
                                    onAskBarcodeAi = { product, remKcal, remProtein ->
                                        aiCoachViewModel.analyzeBarcodeProduct(product, prefs, remKcal, remProtein)
                                    },
                                    onClearBarcodeAi = aiCoachViewModel::clearBarcodeAdvice,
                                    workoutSessions = allWorkoutSessions
                                )
                            }
                            CoreMetricTab.STATS -> ProgressScreen(
                                quickEntry = quickEntry == CoreMetricTab.STATS && selectedTab == CoreMetricTab.STATS,
                                consumeQuickEntry = { quickEntry = null },
                                viewModel = progressViewModel,
                                prefs = prefs,
                                onOpenDiary = { date ->
                                    nutritionViewModel.selectDate(date)
                                    selectedTab = CoreMetricTab.FUEL
                                },
                                onOpenTrain = { selectedTab = CoreMetricTab.TRAIN },
                                onSetBodyPreferences = { hidden, waist ->
                                    scope.launch { prefsRepo.setBodyPreferences(hidden, waist) }
                                },
                                onSetGoalWeightKg = { kg ->
                                    scope.launch { prefsRepo.setGoalWeightKg(kg) }
                                },
                                onOpenSettings = { showSettings = true },
                                onShowMessage = showMessage
                            )
                            CoreMetricTab.FAMILY -> FamilyScreen(
                                viewModel = familyViewModel,
                            pinned = prefs.showFamilyTab,
                            pin = { value -> scope.launch { prefsRepo.setShowFamilyTab(value) } },
                            onOpenSettings = {
                                familyProfileOrigin = null
                                showSettings = true
                            },
                                onShowMessage = showMessage
                            )
                            }
                        }
                    }
                }
            }
        }
    }

    var showQuickDescribeMeal by rememberSaveable { mutableStateOf(false) }

    if (showQuickLogSheet) {
        val imperial = prefs.waterUnit == WaterUnit.OZ
        val amounts = if (imperial) listOf(118, 237, 473) else listOf(150, 250, 500)
        val quickWaterMl = waterAmount
        val favorites by nutritionViewModel.favoriteFoods.collectAsStateWithLifecycle()
        val supplementsList by nutritionViewModel.supplements.collectAsStateWithLifecycle()
        val dueSupps = supplementsList.filter { !it.completedToday }.map { item ->
            item.habit.name to {
                nutritionViewModel.toggleSupplement(item)
                showMessage("Marked ${item.habit.name} taken.")
            }
        }
        val eatAgain = favorites.take(4).map { fav ->
            fav.name to {
                showQuickLogSheet = false
                nutritionViewModel.logFavoriteFood(fav, app.rynpace.github.ui.nutrition.MealSlotSelector.resolveInitialSlot())
                onRefreshWidget()
                showMessage("Logged ${fav.name}.")
            }
        }
        fun addWater(ml: Int) {
            if (!showQuickLogSheet) return
            showQuickLogSheet = false
            recordWater(ml)
        }
        ModalBottomSheet(
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            onDismissRequest = { showQuickLogSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            QuickLogSheetContent(
                quickWaterLabel = UnitFormatters.formatWater(quickWaterMl, prefs.waterUnit),
                waterUnit = prefs.waterUnit,
                waterChoices = (listOf(quickWaterMl) + amounts).distinct().take(3).associateWith { UnitFormatters.formatWater(it, prefs.waterUnit) },
                onChooseWater = ::addWater,
                onScanFood = {
                    showQuickLogSheet = false
                    quickEntry = CoreMetricTab.FUEL
                    selectedTab = CoreMetricTab.FUEL
                },
                active = activeWorkout.isActive,
                pins = prefs.quickPins,
                onSavePins = { scope.launch { prefsRepo.setQuickPins(it) } },
                onLogWater = { addWater(quickWaterMl) },
                onStartWorkout = {
                    showQuickLogSheet = false
                    selectedTab = CoreMetricTab.TRAIN
                    if (!workoutViewModel.activeWorkout.value.isActive) {
                        workoutViewModel.startEmptySession()
                    }
                },
                onOpenFood = {
                    showQuickLogSheet = false
                    openDiarySearch = true
                        selectedTab = CoreMetricTab.FUEL
                    },
                onOpenStats = {
                        showQuickLogSheet = false
                        quickEntry = CoreMetricTab.STATS
                        selectedTab = CoreMetricTab.STATS
                    },
                onOpenAiMeal = {
                        showQuickLogSheet = false
                        fuelMealDay = null
                        showAiMealSheet = true
                    },
                onOpenAiCoach = {
                        showQuickLogSheet = false
                        showAiHubTab = 0
                    },
                onDescribeMeal = {
                    showQuickLogSheet = false
                    showQuickDescribeMeal = true
                },
                onRepeatYesterday = {
                    showQuickLogSheet = false
                    nutritionViewModel.copyYesterdayAll()
                    selectedTab = CoreMetricTab.FUEL
                },
                dueSupplements = dueSupps,
                eatAgainItems = eatAgain
            )
        }
    }

    if (showQuickDescribeMeal) {
        app.rynpace.github.ui.nutrition.DescribeMealBottomSheet(
            initialSlot = app.rynpace.github.ui.nutrition.MealSlotSelector.resolveInitialSlot(),
            onLogItems = { slot, items ->
                items.forEach { item ->
                    val scale = item.servingGrams / 100.0
                    val food = item.matchedFood
                    nutritionViewModel.logFood(
                        mealSlot = slot,
                        name = food.name,
                        servingGrams = item.servingGrams,
                        calories = item.calories,
                        proteinG = item.proteinG,
                        carbsG = item.carbsG,
                        fatG = item.fatG,
                        fiberG = item.fiberG,
                        vitaminCMg = (food.vitaminCMgPer100g ?: 0.0) * scale,
                        calciumMg = (food.calciumMgPer100g ?: 0.0) * scale,
                        ironMg = (food.ironMgPer100g ?: 0.0) * scale,
                        potassiumMg = (food.potassiumMgPer100g ?: 0.0) * scale,
                        magnesiumMg = (food.magnesiumMgPer100g ?: 0.0) * scale,
                        healthScore = app.rynpace.github.data.nutrition.FoodQualityAndMicrosEngine.scorePackagedOrWholeFood(
                            novaGroup = 1,
                            additivesCount = 0,
                            fiberPer100g = food.fiberPer100g ?: 0.0,
                            proteinPer100g = food.proteinPer100g
                        )
                    )
                }
                onRefreshWidget()
                showMessage("Logged ${items.size} item${if (items.size == 1) "" else "s"} to ${slot.name.lowercase()}.")
            },
            onDismiss = { showQuickDescribeMeal = false }
        )
    }

    if (showAiMealSheet) {
        AiMealLoggerSheet(
            initialDate = fuelMealDay ?: app.rynpace.github.data.CoreMetricDomain.todayDateKey(),
            initialSlot = fuelMealSlot.takeIf { fuelMealDay != null }
                ?: app.rynpace.github.ui.nutrition.MealSlotSelector.resolveInitialSlot(),
            viewModel = aiCoachViewModel,
            onDismiss = {
                aiCoachViewModel.clearParsedFoodState()
                showAiMealSheet = false
            },
            onOpenModelsSetup = {
                aiCoachViewModel.clearParsedFoodState()
                showAiMealSheet = false
                showAiHubTab = 1
            },
            onLogged = { msg ->
                showAiMealSheet = false
                showMessage(msg)
            }
        )
    }

    if (showAiWorkoutSheet) {
        AiWorkoutLoggerSheet(
            viewModel = aiCoachViewModel,
            prefs = prefs,
            onDismiss = {
                aiCoachViewModel.clearParsedWorkoutState()
                showAiWorkoutSheet = false
            },
            onOpenModelsSetup = {
                aiCoachViewModel.clearParsedWorkoutState()
                showAiWorkoutSheet = false
                showAiHubTab = 1
            },
            onLogged = { msg ->
                showAiWorkoutSheet = false
                showMessage(msg)
            }
        )
    }

    if (showAiSplitSheet) {
        AiSplitArchitectSheet(
            viewModel = aiCoachViewModel,
            onDismiss = {
                aiCoachViewModel.clearGeneratedSplit()
                showAiSplitSheet = false
            },
            onOpenModelsSetup = {
                aiCoachViewModel.clearGeneratedSplit()
                showAiSplitSheet = false
                showAiHubTab = 1
            },
            onApplied = { msg ->
                showAiSplitSheet = false
                showMessage(msg)
            }
        )
    }

    if (showAiMealPlanSheet) {
        AiTomorrowMealPlanSheet(
            viewModel = aiCoachViewModel,
            prefs = prefs,
            hasConfiguredTargets = tracking.hasConfiguredTargets,
            onDismiss = {
                aiCoachViewModel.clearGeneratedMealPlan()
                showAiMealPlanSheet = false
            },
            onOpenModelsSetup = {
                aiCoachViewModel.clearGeneratedMealPlan()
                showAiMealPlanSheet = false
                showAiHubTab = 1
            },
            onApplied = { msg ->
                showAiMealPlanSheet = false
                showMessage(msg)
                onRefreshWidget()
            }
        )
    }

    if (showHealthConnectRationaleDialog) {
        HealthConnectPermissionsRationaleDialog(
            onDismiss = { showHealthConnectRationaleDialog = false },
            onOpenHealthConnectSettings = {
                showHealthConnectRationaleDialog = false
                runCatching {
                    appContextForEffects.startActivity(HealthConnectManager.createManageSettingsIntent(appContextForEffects))
                }
            }
        )
    }

    activeReminderRoute?.let { route ->
        ReminderTapActionDialog(
            route = route,
            onConfirmToggleHabit = { matched ->
                wellnessViewModel.toggleHabit(matched)
                activeReminderRoute = null
                showMessage("Checked off \"${matched.habit.name}\".")
            },
            onConfirmCreateAndCompleteHabit = { name, note ->
                wellnessViewModel.addAndCompleteHabit(
                    name = name,
                    category = "Supplement",
                    targetLabel = note.ifBlank { "Daily" }
                )
                activeReminderRoute = null
                showMessage("Added and completed \"$name\" for Today.")
            },
            onConfirmSearchFood = { query ->
                selectedTab = CoreMetricTab.FUEL
                nutritionViewModel.updateSearchQuery(query)
                nutritionViewModel.searchFoods(query)
                openDiarySearch = true
                activeReminderRoute = null
            },
            onConfirmQuickLogFood = { name, kcal, proteinG ->
                nutritionViewModel.logFood(
                    mealSlot = MealSlot.SNACKS,
                    name = name,
                    servingGrams = 100.0,
                    calories = kcal,
                    proteinG = proteinG,
                    carbsG = 0.0,
                    fatG = 0.0
                )
                onRefreshWidget()
                activeReminderRoute = null
                showMessage("Logged \"$name\" (${kcal.toInt()} kcal).")
            },
            onDismiss = { activeReminderRoute = null }
        )
    }
    }
    }
}

internal fun computeDockQuickLogInsertIndex(tabCount: Int): Int = tabCount / 2

/** Keep quick entry reachable while an optional extra tab or large text scrolls. */
@Composable
internal fun RynpaceDock(
    tabs: List<CoreMetricTab>,
    selected: CoreMetricTab,
    showQuickLog: Boolean,
    onSelect: (CoreMetricTab) -> Unit,
    onQuickLog: () -> Unit,
    activeWorkoutClock: String? = null,
    label: @Composable (CoreMetricTab) -> String = { stringResource(it.labelRes) }
) {
    val insertIndex = computeDockQuickLogInsertIndex(tabs.size)
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 580.dp).fillMaxWidth(),
            shape = RoundedCornerShape(36.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 4.dp
        ) {
            BoxWithConstraints(
                Modifier.padding(
                    horizontal = 8.dp,
                    vertical = if (LocalDensity.current.fontScale >= 1.4f) 10.dp else 5.dp
                )
            ) {
                val slotWidth = (50 * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp
                val scroll = !showQuickLog && maxWidth < slotWidth * tabs.size
                val stacked = showQuickLog && maxWidth < slotWidth * tabs.size + 50.dp
                val add: @Composable () -> Unit = {
                    Surface(
                        onClick = onQuickLog,
                        modifier = Modifier
                            .size(48.dp)
                            .tactilePress(0.92f)
                            .testTag("global_quick_log_fab"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.rynpace_quick_log),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
                if (stacked) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        androidx.compose.foundation.layout.FlowRow(
                            modifier = Modifier.weight(1f).selectableGroup(),
                            maxItemsInEachRow = 2,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            tabs.forEach { tab ->
                                val active = tab == selected
                                val ink = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .selectable(active, role = Role.Tab) { onSelect(tab) }
                                        .testTag("nav_${tab.route}")
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(if (active) tab.selectedIcon else tab.unselectedIcon, null, Modifier.size(20.dp), tint = ink)
                                    Spacer(Modifier.height(2.dp))
                                    Text(label(tab), color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                        }
                        add()
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier
                                .weight(1f)
                                .then(
                                    if (scroll) Modifier.horizontalScroll(rememberScrollState()).testTag("bottom_nav_dock_scrollable")
                                    else Modifier
                                )
                                .selectableGroup(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tabs.forEachIndexed { i, tab ->
                                if (i == insertIndex && !scroll && showQuickLog) {
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        add()
                                    }
                                }
                                val active = selected == tab
                                val ink = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                Column(
                                    Modifier
                                        .then(if (scroll) Modifier.widthIn(min = slotWidth) else Modifier.weight(1f))
                                        .heightIn(min = 52.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .selectable(active, role = Role.Tab, onClick = { onSelect(tab) })
                                        .testTag("nav_${tab.route}")
                                        .padding(horizontal = 2.dp, vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        if (active) tab.selectedIcon else tab.unselectedIcon,
                                        null,
                                        Modifier.size(22.dp),
                                        tint = ink
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        label(tab),
                                        color = ink,
                                        softWrap = false,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.5.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                        )
                                    )
                                }
                            }
                        }
                        if (scroll && showQuickLog) add()
                    }
                }
            }
        }
    }
}
