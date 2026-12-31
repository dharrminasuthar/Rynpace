package app.rynpace.github.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Female
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Male
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Watch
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.R
import app.rynpace.github.data.ActivityLevel
import app.rynpace.github.data.BiologicalSex
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CsvColumnMappingOverride
import app.rynpace.github.data.CsvDateOrder
import app.rynpace.github.data.CsvDuplicateHandling
import app.rynpace.github.data.CsvDuplicatePreview
import app.rynpace.github.data.CsvExportHelper
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.CsvMigrationSummary
import app.rynpace.github.data.CsvRecordReader
import app.rynpace.github.data.CsvTypedPreview
import app.rynpace.github.data.CsvWeightUnitAssumption
import app.rynpace.github.data.FitnessGoal
import app.rynpace.github.data.ai.AiVaultState
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.platform.BackupFileKind
import app.rynpace.github.data.platform.BackupRestoreDiff
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.platform.FullBackupInspection
import app.rynpace.github.data.platform.HealthConnectAvailability
import app.rynpace.github.data.platform.LocalDataSnapshot
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.platform.RestoreSummary
import app.rynpace.github.data.preferences.AvatarGender
import app.rynpace.github.data.preferences.CustomReminderCodec
import app.rynpace.github.data.preferences.CustomTimedReminder
import app.rynpace.github.data.preferences.DietaryAlertFlag
import app.rynpace.github.data.preferences.DistanceUnit
import app.rynpace.github.data.preferences.HealthConnectSourcePriority
import app.rynpace.github.data.preferences.LengthUnit
import app.rynpace.github.data.preferences.ReminderCategory
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.data.preferences.WeightUnit
import app.rynpace.github.ui.components.FeaturePermissionAction
import app.rynpace.github.ui.components.FitnessTerm
import app.rynpace.github.ui.components.GlossaryTermHelpButton
import app.rynpace.github.ui.components.LocalAiHubController
import app.rynpace.github.ui.components.PermissionPromptHelper
import app.rynpace.github.ui.nutrition.CalorieCalculatorSheet
import app.rynpace.github.ui.reminders.AddEditTimedReminderDialog
import app.rynpace.github.ui.reminders.TimedSupplementAndFoodRemindersCard
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.wellness.HealthConnectFeedback
import app.rynpace.github.ui.wellness.HealthConnectFeedbackTone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import kotlin.math.roundToInt

private data class PendingCsvImportReview(
    val isWorkouts: Boolean,
    val csvContent: String,
    val preview: CsvDuplicatePreview,
    val typedPreview: CsvTypedPreview? = null
)

private data class SettingsNavAnchor(
    val firstVisibleItemIndex: Int,
    val firstVisibleItemScrollOffset: Int,
    val searchQuery: String,
    val selectedCategory: SettingsCategory?
) : java.io.Serializable

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    prefs: UserPreferences,
    prefsRepo: UserPreferencesRepository,
    notificationHelper: NotificationHelper,
    nutritionProfile: NutritionProfileEntity,
    hasSavedTargets: Boolean = true,
    stepGoal: Int,
    onSaveNutritionTargets: (kcal: Int, protein: Int, carbs: Int, fat: Int, waterMl: Int) -> Unit,
    onApplyCalculatorTargets: (
        weightKg: Double,
        heightCm: Double,
        ageYears: Int,
        sex: BiologicalSex,
        activity: ActivityLevel,
        goal: FitnessGoal,
        proteinPct: Int,
        carbsPct: Int,
        fatPct: Int
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onSaveStepGoal: (Int) -> Unit,
    onExportBackupJson: suspend () -> Result<String>,
    onRestoreBackupJson: suspend (String, Boolean) -> Result<RestoreSummary>,
    onImportFamilyPackJson: suspend (String) -> Result<String> = {
        Result.failure(UnsupportedOperationException())
    },
    onBuildCsvExport: suspend (CsvExportScope) -> String = { "" },
    onPreviewWorkoutsCsv: suspend (String) -> Result<CsvDuplicatePreview> = {
        Result.failure(IllegalStateException())
    },
    onPreviewNutritionCsv: suspend (String) -> Result<CsvDuplicatePreview> = {
        Result.failure(IllegalStateException())
    },
    onImportWorkoutsCsv: suspend (String, CsvDuplicateHandling) -> Result<CsvMigrationSummary> = { _, _ ->
        Result.failure(IllegalStateException())
    },
    onImportNutritionCsv: suspend (String, CsvDuplicateHandling) -> Result<CsvMigrationSummary> = { _, _ ->
        Result.failure(IllegalStateException())
    },
    onInspectLocalBackupSnapshot: suspend () -> LocalDataSnapshot? = { null },
    onPreviewWorkoutsCsvTyped: (suspend (String, CsvColumnMappingOverride, CsvWeightUnitAssumption, CsvDateOrder) -> Result<CsvTypedPreview>)? = null,
    onPreviewNutritionCsvTyped: (suspend (String, CsvColumnMappingOverride, CsvDateOrder) -> Result<CsvTypedPreview>)? = null,
    onCommitTypedCsvPreview: (suspend (CsvTypedPreview, CsvDuplicateHandling) -> Result<CsvMigrationSummary>)? = null,
    transferCoordinator: DataTransferViewModel? = null,
    documentPicker: SettingsDocumentPicker? = null,
    healthDisconnectPending: Boolean = false,
    healthConnectStatusLabel: String = stringResource(R.string.settings_ui_health_default),
    healthConnectAvailability: HealthConnectAvailability = HealthConnectAvailability.AVAILABLE,
    isHealthConnectConnected: Boolean = false,
    healthConnectGrantedCount: Int = 0,
    healthConnectTotalPermissions: Int = 0,
    isSyncingHealthConnect: Boolean = false,
    healthConnectFeedback: HealthConnectFeedback? = null,
    onRefreshHealthConnectStatus: () -> Unit = {},
    onConnectHealthConnect: () -> Unit = {},
    onSyncHealthConnect: () -> Unit = {},
    onPushHealthConnect: () -> Unit = {},
    onShowHealthConnectRationale: () -> Unit = {},
    connectedServices: AiVaultState = AiVaultState(),
    onDisconnect: suspend (ConnectedService) -> Unit = { throw UnsupportedOperationException() },
    snapshot: app.rynpace.github.data.platform.HealthConnectSnapshot? = null,
    testSync: (suspend () -> Result<app.rynpace.github.data.platform.HealthConnectSnapshot>)? = null,
    onFamily: (() -> Unit)? = null,
    onTrainingKit: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val contextLabels = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val settingsLifecycleOwner = LocalLifecycleOwner.current
    val listState = rememberLazyListState()
    val activeTransferCoordinator = transferCoordinator ?: remember { DataTransferViewModel() }
    val transferState by activeTransferCoordinator.state.collectAsStateWithLifecycle()
    val isTransferBusy = transferState is DataTransferUiState.InProgress

    // Audit 17: Categorized & searchable settings state with Back restoration
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf<SettingsCategory?>(null) }
    var highlightedSectionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var previousNavAnchor by rememberSaveable { mutableStateOf<SettingsNavAnchor?>(null) }

    val searchResults = remember(searchQuery, onFamily != null, androidx.compose.ui.platform.LocalConfiguration.current) {
        SettingsSearchIndex.search(contextLabels, searchQuery)
            .filter { it.sectionKey != SettingsSectionKeys.FAMILY_GROUPS || onFamily != null }
    }

    var privacyCenter by rememberSaveable { mutableStateOf(false) }

    fun openSection(key: String) {
        if (key == SettingsSectionKeys.FAMILY_GROUPS) {
            onFamily?.invoke()
            return
        }
        privacyCenter = false
        previousNavAnchor = SettingsNavAnchor(
            firstVisibleItemIndex = listState.firstVisibleItemIndex,
            firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
            searchQuery = searchQuery,
            selectedCategory = selectedCategory
        )
        searchQuery = ""
        selectedCategory = null
        highlightedSectionKey = key
        scope.launch { withFrameNanos { }; listState.scrollToItem(0) }
    }


    fun handleSettingsBack() {
        val anchor = previousNavAnchor
        when {
            anchor != null -> {
                previousNavAnchor = null
                highlightedSectionKey = null
                searchQuery = anchor.searchQuery
                selectedCategory = anchor.selectedCategory
                scope.launch {
                    withFrameNanos { }
                    listState.scrollToItem(
                        anchor.firstVisibleItemIndex,
                        anchor.firstVisibleItemScrollOffset
                    )
                }
            }
            searchQuery.isNotBlank() || selectedCategory != null -> {
                searchQuery = ""
                selectedCategory = null
                highlightedSectionKey = null
            }
            else -> onBack()
        }
    }

    BackHandler(onBack = ::handleSettingsBack)

    var permRefreshTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }

    // Refresh Health Connect availability & permissions whenever returning to Settings (#127 & Audit 06)
    DisposableEffect(settingsLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permRefreshTick++
                onRefreshHealthConnectStatus()
            }
        }
        settingsLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { settingsLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (privacyCenter) {
        PrivacyCenter(
            prefs.privacyLockEnabled && prefs.privacyPinHash.isNotBlank(),
            healthConnectGrantedCount, isSyncingHealthConnect, connectedServices, permRefreshTick,
            ::openSection, onDisconnect, onRefreshHealthConnectStatus,
            onClose = { privacyCenter = false },
            transferActive = isTransferBusy,
            healthDisconnectPending = healthDisconnectPending
        )
    }

    LaunchedEffect(healthConnectFeedback?.id) {
        healthConnectFeedback?.let { feedback ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(feedback.detail.resolve(contextLabels))
        }
    }

    // Editable daily target fields
    var kcalInput by remember(hasSavedTargets, nutritionProfile.calorieTarget) {
        mutableStateOf(if (hasSavedTargets) nutritionProfile.calorieTarget.toString() else "")
    }
    var proteinInput by remember(hasSavedTargets, nutritionProfile.proteinTargetG) {
        mutableStateOf(if (hasSavedTargets) nutritionProfile.proteinTargetG.toString() else "")
    }
    var carbsInput by remember(hasSavedTargets, nutritionProfile.carbsTargetG) {
        mutableStateOf(if (hasSavedTargets) nutritionProfile.carbsTargetG.toString() else "")
    }
    var fatInput by remember(hasSavedTargets, nutritionProfile.fatTargetG) {
        mutableStateOf(if (hasSavedTargets) nutritionProfile.fatTargetG.toString() else "")
    }
    var waterInput by remember(hasSavedTargets, nutritionProfile.waterTargetMl, prefs.waterUnit) {
        mutableStateOf(if (hasSavedTargets) UnitFormatters.mlToDisplay(nutritionProfile.waterTargetMl, prefs.waterUnit).roundToInt().toString() else "")
    }
    var stepGoalInput by remember(stepGoal) {
        mutableStateOf(stepGoal.toString())
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        results.forEach { (perm, granted) ->
            PermissionPromptHelper.recordPromptResult(context, perm, granted)
        }
        permRefreshTick++
        scope.launch { snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_permissions_updated)) }
    }

    // Retain only the requested operation and stable ID, never a stale reminder or callback.
    var pendingNotification by rememberSaveable { mutableStateOf<String?>(null) }
    var returningFromNotificationSettings by rememberSaveable { mutableStateOf(false) }

    fun resumeNotificationRequest(granted: Boolean) {
        val action = pendingNotification ?: return
        pendingNotification = null
        returningFromNotificationSettings = false
        val message = completeNotificationRequest(context, action, granted, prefs.customReminders,
            reschedule = { notificationHelper.syncScheduledReminders(prefs) },
            test = notificationHelper::sendTestNotification,
            preview = notificationHelper::sendCustomReminderPreview)
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    androidx.compose.runtime.LaunchedEffect(permRefreshTick) {
        if (returningFromNotificationSettings &&
            settingsLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            resumeNotificationRequest(notificationHelper.hasNotificationPermission())
        }
    }
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PermissionPromptHelper.recordPromptResult(
                context = context, permission = Manifest.permission.POST_NOTIFICATIONS, granted = granted
            )
        }
        permRefreshTick++
        resumeNotificationRequest(granted && notificationHelper.hasNotificationPermission())
    }

    fun notificationPermissionAction(): FeaturePermissionAction {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return FeaturePermissionAction.NOT_REQUIRED_ON_OS
        }
        return PermissionPromptHelper.resolveActionForContext(
            context = context,
            permission = Manifest.permission.POST_NOTIFICATIONS,
            requiredMinSdk = Build.VERSION_CODES.TIRAMISU
        )
    }

    val notifPermissionAction = remember(context, permRefreshTick) { notificationPermissionAction() }

    fun requestNotificationPermissionIfNeeded(operation: String = "schedule") {
        if (pendingNotification != null) return
        pendingNotification = operation
        val action = notificationPermissionAction()
        when {
            notificationHelper.hasNotificationPermission() -> resumeNotificationRequest(true)
            action == FeaturePermissionAction.REQUEST_RUNTIME_PERMISSION &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> {
                returningFromNotificationSettings = true
                if (!PermissionPromptHelper.openAppSettings(context, openNotificationSettings = true)) {
                    resumeNotificationRequest(false)
                }
            }
        }
    }

    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    var pendingRestoreInspection by remember { mutableStateOf<FullBackupInspection?>(null) }
    var pendingRestoreDiff by remember { mutableStateOf<BackupRestoreDiff?>(null) }
    var pendingFamilyPackJson by remember { mutableStateOf<String?>(null) }
    var pendingEncryptedRestoreJson by remember { mutableStateOf<String?>(null) }
    var warnReadableBackup by remember { mutableStateOf(false) }
    var showEncryptPasswordDialog by remember { mutableStateOf(false) }
    val picker = documentPicker ?: rememberSettingsDocuments(activeTransferCoordinator) {}
    var showSetPinDialog by remember { mutableStateOf(false) }
    var showCalculatorSheet by rememberSaveable { mutableStateOf(false) }
    var exportScope by rememberSaveable { mutableStateOf(CsvExportScope.COMBINED) }
    var showTimedReminderDialog by remember { mutableStateOf(false) }
    var editingTimedReminder by remember { mutableStateOf<CustomTimedReminder?>(null) }
    var timedReminderDefaultCategory by remember { mutableStateOf(ReminderCategory.SUPPLEMENT) }
    var pasteCsvMode by remember { mutableStateOf<String?>(null) } // "WORKOUTS" or "NUTRITION"
    var pendingCsvReview by remember { mutableStateOf<PendingCsvImportReview?>(null) }
    var isImportingCsv by remember { mutableStateOf(false) }
    var pendingUnitSwitch by remember { mutableStateOf<Pair<WeightUnit, suspend () -> Unit>?>(null) }

    var previewJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun requestCsvPreview(
        isWorkouts: Boolean,
        csv: String,
        mapping: CsvColumnMappingOverride = CsvColumnMappingOverride(),
        weightUnit: CsvWeightUnitAssumption = CsvWeightUnitAssumption.AUTO,
        dateOrder: CsvDateOrder = CsvDateOrder.AUTO_REJECT_AMBIGUOUS
    ) {
        previewJob?.cancel()
        previewJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
            val typedProvider = if (isWorkouts) onPreviewWorkoutsCsvTyped else null
            val nutritionTypedProvider = if (!isWorkouts) onPreviewNutritionCsvTyped else null
            if (isWorkouts && typedProvider != null) {
                val res = try {
                    typedProvider(csv, mapping, weightUnit, dateOrder)
                } catch (e: CancellationException) {
                    throw e
                } catch (err: Throwable) {
                    Result.failure(err)
                }
                res.fold(
                    onSuccess = { typed ->
                        pendingCsvReview = PendingCsvImportReview(
                            isWorkouts = true,
                            csvContent = csv,
                            preview = CsvDuplicatePreview(
                                sourceFormat = typed.sourceFormat,
                                totalCandidateItems = typed.totalCandidateItems,
                                newItems = typed.newSessionsOrDays,
                                duplicateItems = typed.duplicateSessionsOrItems,
                                duplicateExamples = typed.duplicateExamples,
                                uncertainMatchCount = typed.uncertainMatchCount,
                                uncertainMatchExamples = typed.uncertainMatchExamples
                            ),
                            typedPreview = typed
                        )
                    },
                    onFailure = { err ->
                        snackbarHostState.showSnackbar(err.localizedMessage ?: contextLabels.getString(R.string.settings_notice_workout_csv_preview_failed))
                    }
                )
            } else if (!isWorkouts && nutritionTypedProvider != null) {
                val res = try {
                    nutritionTypedProvider(csv, mapping, dateOrder)
                } catch (e: CancellationException) {
                    throw e
                } catch (err: Throwable) {
                    Result.failure(err)
                }
                res.fold(
                    onSuccess = { typed ->
                        pendingCsvReview = PendingCsvImportReview(
                            isWorkouts = false,
                            csvContent = csv,
                            preview = CsvDuplicatePreview(
                                sourceFormat = typed.sourceFormat,
                                totalCandidateItems = typed.totalCandidateItems,
                                newItems = typed.newSessionsOrDays,
                                duplicateItems = typed.duplicateSessionsOrItems,
                                duplicateExamples = typed.duplicateExamples,
                                uncertainMatchCount = typed.uncertainMatchCount,
                                uncertainMatchExamples = typed.uncertainMatchExamples
                            ),
                            typedPreview = typed
                        )
                    },
                    onFailure = { err ->
                        snackbarHostState.showSnackbar(err.localizedMessage ?: contextLabels.getString(R.string.settings_notice_nutrition_csv_preview_failed))
                    }
                )
            } else {
                val previewRes = try {
                    if (isWorkouts) onPreviewWorkoutsCsv(csv) else onPreviewNutritionCsv(csv)
                } catch (e: CancellationException) {
                    throw e
                } catch (err: Throwable) {
                    Result.failure(err)
                }
                previewRes.fold(
                    onSuccess = { preview ->
                        pendingCsvReview = PendingCsvImportReview(
                            isWorkouts = isWorkouts,
                            csvContent = csv,
                            preview = preview
                        )
                    },
                    onFailure = { err ->
                        snackbarHostState.showSnackbar(
                            err.localizedMessage ?: if (isWorkouts) contextLabels.getString(R.string.settings_notice_workout_csv_preview_failed) else contextLabels.getString(R.string.settings_notice_nutrition_csv_preview_failed)
                        )
                    }
                )
            }
            } finally {
                if (previewJob == coroutineContext[kotlinx.coroutines.Job]) previewJob = null
            }
        }
        previewJob?.start()
    }

    fun executeCsvImport(
        isWorkouts: Boolean,
        csv: String,
        handling: CsvDuplicateHandling,
        typedPreview: CsvTypedPreview? = null
    ) {
        val kind = if (isWorkouts) DataTransferKind.CSV_WORKOUT_IMPORT else DataTransferKind.CSV_NUTRITION_IMPORT
        val started = activeTransferCoordinator.launchTransfer(
            kind = kind,
            initialStage = DataTransferStage.VALIDATING,
            initialMessage = if (isWorkouts) contextLabels.getString(R.string.settings_ui_validating_workout_csv_rows) else contextLabels.getString(R.string.settings_ui_validating_nutrition_csv_rows),
            cancellable = true
        ) {
            isImportingCsv = true
            try {
                updateStage(
                    stage = DataTransferStage.COMMITTING,
                    message = if (isWorkouts) contextLabels.getString(R.string.settings_ui_saving_workouts_to_local_diary) else contextLabels.getString(R.string.settings_ui_saving_food_entries_to_local_diary),
                    cancellable = false
                )
                val res = if (typedPreview != null && onCommitTypedCsvPreview != null) {
                    onCommitTypedCsvPreview(typedPreview, handling)
                } else if (isWorkouts) {
                    onImportWorkoutsCsv(csv, handling)
                } else {
                    onImportNutritionCsv(csv, handling)
                }
                val summary = res.getOrThrow()
                pendingCsvReview = null
                val imported = contextLabels.getQuantityString(
                    if (isWorkouts) R.plurals.settings_ui_workouts else R.plurals.settings_ui_entries,
                    if (isWorkouts) summary.sessionsOrDaysImported else summary.rowsImported,
                    if (isWorkouts) summary.sessionsOrDaysImported else summary.rowsImported
                )
                val detailCount = if (isWorkouts) summary.rowsImported else summary.sessionsOrDaysImported
                val detail = contextLabels.getQuantityString(
                    if (isWorkouts) R.plurals.settings_ui_sets else R.plurals.settings_ui_days, detailCount, detailCount
                )
                val counts = buildList {
                    add(contextLabels.getString(R.string.settings_ui_import_count, imported, detail))
                    if (summary.duplicatesSkipped > 0) add(contextLabels.getString(R.string.settings_ui_duplicates_skipped, summary.duplicatesSkipped))
                    if (summary.rejectedRows.isNotEmpty()) add(contextLabels.getString(R.string.settings_ui_invalid_rows_skipped, summary.rejectedRows.size))
                }
                val onlyDuplicates = summary.rowsImported == 0 && summary.duplicatesSkipped > 0
                val isPartial = summary.rejectedRows.isNotEmpty() || onlyDuplicates
                val headline = if (onlyDuplicates) {
                    contextLabels.getQuantityString(R.plurals.settings_ui_skip_duplicates,
                        summary.duplicatesSkipped, summary.duplicatesSkipped, summary.sourceFormat)
                } else {
                    contextLabels.getString(R.string.settings_ui_imported_source, imported, detail, summary.sourceFormat)
                }
                DataTransferCompletion(
                    outcome = if (isPartial) DataTransferOutcome.PARTIAL else DataTransferOutcome.SUCCESS,
                    headline = headline,
                    sectionCounts = counts,
                    retryHint = if (summary.rejectedRows.isNotEmpty()) {
                        contextLabels.getString(R.string.settings_ui_some_rows_had_invalid_values_and)
                    } else null
                )
            } finally {
                isImportingCsv = false
            }
        }
        if (!started) {
            scope.launch { snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_another_backup_or_csv_transfer_is_already_running)) }
        }
    }

    fun readCsvFile(uri: android.net.Uri?, workouts: Boolean) {
        if (uri == null) return
        previewJob?.cancel()
        previewJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val csv = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { CsvRecordReader.readDocument(it) }
                }
                ensureActive()
                if (csv.isNullOrBlank()) {
                    snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_could_not_read_selected_csv_file))
                } else {
                    previewJob = null
                    requestCsvPreview(isWorkouts = workouts, csv = csv)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                snackbarHostState.showSnackbar(error.localizedMessage ?: contextLabels.getString(R.string.settings_notice_unable_to_read_csv))
            } finally {
                if (previewJob == coroutineContext[kotlinx.coroutines.Job]) previewJob = null
            }
        }
        previewJob?.start()
    }

    val csvRequest by activeTransferCoordinator.csvRequest.collectAsStateWithLifecycle(
        minActiveState = Lifecycle.State.RESUMED
    )
    LaunchedEffect(csvRequest) {
        val request = csvRequest ?: return@LaunchedEffect
        if (!activeTransferCoordinator.claimCsvRequest(request)) return@LaunchedEffect
        try {
            val uri = request.shareUri
            if (uri == null) {
                picker.launch(SettingsFile.CSV, request.fileName, null)
            } else {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, contextLabels.getString(R.string.settings_ui_share_subject, request.label))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, contextLabels.getString(R.string.settings_ui_share_csv_report)))
                activeTransferCoordinator.completeCsvRequest(uri)
            }
        } catch (error: Exception) {
            activeTransferCoordinator.failCsvRequest(error)
        }
    }

    fun startCsvExport(share: Boolean) {
        val selected = exportScope
        val appContext = context.applicationContext
        val fileName = app.rynpace.github.data.ExportSafetyPolicy.csvExportFilename(
            scope = selected, dateKey = CoreMetricDomain.todayDateKey()
        )
        activeTransferCoordinator.exportCsv(
            label = contextLabels.getString(selected.labelRes()),
            fileName = fileName,
            build = { withContext(Dispatchers.Default) { onBuildCsvExport(selected) } },
            prepareShare = if (share) { csv ->
                withContext(Dispatchers.IO) { CsvExportHelper.writeCsvToShareUri(appContext, fileName, csv) }
            } else null,
            write = { uri, csv ->
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: error(contextLabels.getString(R.string.settings_ui_could_not_open_destination_file))
                }
            }
        )
    }

    fun writePlain(uri: android.net.Uri) {
        activeTransferCoordinator.launchTransfer(
            kind = DataTransferKind.BACKUP_EXPORT,
            initialStage = DataTransferStage.PREPARING,
            initialMessage = contextLabels.getString(R.string.settings_ui_packaging_workouts_nutrition_biometrics_and_settings)
        ) {
            val json = onExportBackupJson().getOrThrow()
            checkNotCancelled()
            updateStage(
                stage = DataTransferStage.TRANSFERRING,
                message = contextLabels.getString(R.string.settings_ui_writing_json_backup_to_selected_storage)
            )
            BackupRestoreManager.exportAndWriteBackupToUri(
                exportJsonProvider = { json },
                contentResolver = context.contentResolver,
                uri = uri,
                password = null
            )
            DataTransferCompletion(
                outcome = DataTransferOutcome.SUCCESS,
                headline = contextLabels.getString(R.string.settings_ui_full_json_backup_saved_to_your)
            )
        }
    }

    fun writeEncrypted(uri: android.net.Uri, password: String) {
        activeTransferCoordinator.launchTransfer(
            kind = DataTransferKind.ENCRYPTED_BACKUP_EXPORT,
            initialStage = DataTransferStage.PREPARING,
            initialMessage = contextLabels.getString(R.string.settings_ui_encrypting_backup_with_aes_256_gcm)
        ) {
            val json = onExportBackupJson().getOrThrow()
            checkNotCancelled()
            updateStage(
                stage = DataTransferStage.TRANSFERRING,
                message = contextLabels.getString(R.string.settings_ui_writing_encrypted_backup_file)
            )
            BackupRestoreManager.exportAndWriteBackupToUri(
                exportJsonProvider = { json },
                contentResolver = context.contentResolver,
                uri = uri,
                password = password
            )
            DataTransferCompletion(
                outcome = DataTransferOutcome.SUCCESS,
                headline = contextLabels.getString(R.string.settings_ui_aes_256_password_encrypted_backup_saved)
            )
        }
    }

    fun inspectDocument(uri: android.net.Uri) {
        activeTransferCoordinator.launchTransfer(
            kind = DataTransferKind.BACKUP_RESTORE,
            initialStage = DataTransferStage.TRANSFERRING,
            initialMessage = contextLabels.getString(R.string.settings_ui_reading_selected_backup_file)
        ) {
            val (json, inspection) = BackupRestoreManager.readAndInspectBackupFromUri(
                contentResolver = context.contentResolver,
                uri = uri
            )
            checkNotCancelled()
            updateStage(
                stage = DataTransferStage.VALIDATING,
                message = contextLabels.getString(R.string.settings_ui_validating_backup_schema_and_comparing_with)
            )
            when (inspection.kind) {
                BackupFileKind.ENCRYPTED_BACKUP -> {
                    pendingEncryptedRestoreJson = json
                    DataTransferCompletion(
                        outcome = DataTransferOutcome.SUCCESS,
                        headline = contextLabels.getString(R.string.settings_ui_encrypted_backup_detected_enter_your_backup)
                    )
                }
                BackupFileKind.FAMILY_PACK -> {
                    pendingFamilyPackJson = json
                    DataTransferCompletion(
                        outcome = DataTransferOutcome.SUCCESS,
                        headline = contextLabels.getString(R.string.settings_ui_family_pack_detected_confirm_import_to)
                    )
                }
                BackupFileKind.FULL_BACKUP -> {
                    val localSnapshot = runCatching { onInspectLocalBackupSnapshot() }.getOrNull()
                    pendingRestoreInspection = inspection
                    pendingRestoreDiff = localSnapshot?.let {
                        BackupRestoreManager.buildRestoreDiff(it, inspection)
                    }
                    pendingRestoreJson = json
                    DataTransferCompletion(
                        outcome = DataTransferOutcome.SUCCESS,
                        headline = contextLabels.getString(R.string.settings_ui_backup_validated_review_section_counts_before),
                        sectionCounts = listOf(
                            contextLabels.getString(R.string.settings_ui_workouts_in_file, inspection.workoutsCount),
                            contextLabels.getString(R.string.settings_ui_food_logs_in_file, inspection.foodLogsCount),
                            contextLabels.getString(R.string.settings_ui_family_groups_in_file, inspection.familyGroupsCount)
                        )
                    )
                }
                BackupFileKind.UNSUPPORTED_VERSION, BackupFileKind.INVALID -> {
                    DataTransferCompletion(
                        outcome = DataTransferOutcome.FAILED,
                        headline = inspection.errorMessage ?: contextLabels.getString(R.string.settings_ui_invalid_coremetric_backup_file),
                        retryHint = contextLabels.getString(R.string.settings_ui_choose_a_valid_coremetric_json_backup)
                    )
                }
            }
        }
    }

    val document = activeTransferCoordinator.documents.result
    LaunchedEffect(document) {
        if (document == null) return@LaunchedEffect
        activeTransferCoordinator.documents.claim(document) { password ->
            val uri = document.uri
            if (document.failure) {
                if (document.kind == SettingsFile.CSV) activeTransferCoordinator.completeCsvRequest(null)
                scope.launch { snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_file_selection_interrupted_no_transfer_started_choose_the)) }
            } else if (document.kind == SettingsFile.CSV) {
                activeTransferCoordinator.completeCsvRequest(uri)
            } else if (uri == null) {
                scope.launch { snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_file_selection_cancelled)) }
            } else when (document.kind) {
                SettingsFile.PLAIN -> writePlain(uri)
                SettingsFile.ENCRYPTED -> if (password.isNullOrBlank()) {
                    showEncryptPasswordDialog = true
                } else writeEncrypted(uri, password)
                SettingsFile.RESTORE -> inspectDocument(uri)
                SettingsFile.FOODS -> readCsvFile(uri, workouts = false)
                SettingsFile.WORKOUTS -> readCsvFile(uri, workouts = true)
                else -> Unit
            }
        }
    }

    val cameraGranted = remember(permRefreshTick) {
        isPermissionGranted(context, Manifest.permission.CAMERA)
    }
    val activityGranted = remember(permRefreshTick) {
        isPermissionGranted(context, Manifest.permission.ACTIVITY_RECOGNITION)
    }
    val notifGranted = remember(permRefreshTick) {
        notificationHelper.hasNotificationPermission()
    }

    val isCurrentlyDark = when (prefs.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val activeSection = highlightedSectionKey
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (activeSection == null) {
                            app.rynpace.github.ui.components.RynpaceMark(Modifier.size(34.dp))
                        }
                        Text(
                            text = if (activeSection == null) {
                                stringResource(R.string.settings_profile_title)
                            } else {
                                stringResource(SettingsSearchIndex.titleResForSection(activeSection))
                            },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { privacyCenter = true }, modifier = Modifier.testTag("privacy_open")) {
                        Text(stringResource(R.string.ui_privacy))
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = ::handleSettingsBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.a11y_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        val visibleSectionKeys = listOfNotNull(highlightedSectionKey)


        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Audit 23: Lifecycle-aware backup & CSV transfer status banner (accessible liveRegion)
            DataTransferStatusBanner(
                state = transferState,
                onCancel = activeTransferCoordinator::cancelActiveTransfer,
                onDismiss = activeTransferCoordinator::dismissTerminalState,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            if (highlightedSectionKey == null) Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = {
                        searchQuery = it
                        highlightedSectionKey = null
                    },
                    placeholder = { Text(stringResource(R.string.ui_search_settings_pounds_backup_reminders)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.testTag("settings_search_clear_button")
                            ) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.a11y_clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_search_input")
                )

                if (searchQuery.isBlank()) LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = {
                                selectedCategory = null
                                highlightedSectionKey = null
                            },
                            label = { Text(stringResource(R.string.ui_all)) },
                            modifier = Modifier.testTag("settings_category_all")
                        )
                    }
                    items(SettingsCategory.entries, key = { it.id }) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = {
                                selectedCategory = if (selectedCategory == cat) null else cat
                                highlightedSectionKey = null
                            },
                            label = { Text(stringResource(cat.label)) },
                            modifier = Modifier.testTag("settings_category_${cat.id}")
                        )
                    }
                }

                if (searchQuery.isNotBlank()) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_search_results_list")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (searchResults.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.feature_search_empty, searchQuery),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(6.dp)
                                )
                            } else {
                                searchResults.take(5).forEach { match ->
                                    Surface(
                                        onClick = {
                                            openSection(match.sectionKey)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp)
                                            .testTag("settings_search_result_${match.id}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = stringResource(match.title),
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                                                )
                                                Text(
                                                    text = stringResource(match.category.label),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Text(
                                                text = stringResource(match.subtitle),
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
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().imePadding().testTag("settings_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (highlightedSectionKey == null && searchQuery.isBlank()) {
                    if (selectedCategory == null) item(key = "profile_home") {
                        ProfileHome(prefs, prefsRepo, onTrainingKit, { showCalculatorSheet = true }, ::openSection, onFamily)
                    } else {
                        val cat = selectedCategory!!
                        val links = SettingsSearchIndex.entries.filter { it.category == cat && (it.sectionKey != SettingsSectionKeys.FAMILY_GROUPS || onFamily != null) }.distinctBy { it.sectionKey }
                        item(key = "category_${cat.id}") {
                            SettingsCategoryGroup(cat, links, ::openSection)
                        }
                    }
                }
                if (SettingsSectionKeys.NAVIGATION in visibleSectionKeys) item(key = SettingsSectionKeys.NAVIGATION) {
                    Column {
                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_show_family_in_navigation),
                        subtitle = contextLabels.getString(R.string.settings_ui_hiding_this_tab_keeps_all_your),
                        checked = prefs.showFamilyTab,
                        testTag = "settings_family_navigation",
                        onCheckedChange = { show -> scope.launch { prefsRepo.setShowFamilyTab(show) } }
                    )
                        val activeStarter = remember(prefs.todayCardOrderCsv, prefs.quickPins) {
                            StarterLayout.entries.firstOrNull {
                                it.order == prefs.todayCardOrderCsv && it.pins == prefs.quickPins
                            }
                        }
                        StarterChoices(activeStarter) { layout ->
                            if (layout != null) scope.launch { prefsRepo.useStarter(layout.order, layout.pins) }
                        }
                    }
                }
                if (SettingsSectionKeys.FOCUS_MODULES in visibleSectionKeys) {
                    item(key = SettingsSectionKeys.FOCUS_MODULES) {
                        SettingsFocusModulesSection(
                            highlighted = highlightedSectionKey == SettingsSectionKeys.FOCUS_MODULES,
                            currentPreset = prefs.focusPreset,
                            quietWorkoutMode = prefs.quietWorkoutMode,
                            onSelectPreset = { preset -> scope.launch { prefsRepo.setFocusPreset(preset) } },
                            onToggleQuietWorkoutMode = { enabled -> scope.launch { prefsRepo.setQuietWorkoutMode(enabled) } }
                        )
                    }
                }
                if (SettingsSectionKeys.STORAGE_3D in visibleSectionKeys) {
                    item(key = SettingsSectionKeys.STORAGE_3D) {
                        Settings3DStorageSection(
                            highlighted = highlightedSectionKey == SettingsSectionKeys.STORAGE_3D,
                            preferredSex = if (prefs.avatarGender == AvatarGender.FEMALE) {
                                app.talktofit.exerciseplayer.ExerciseSex.FEMALE
                            } else {
                                app.talktofit.exerciseplayer.ExerciseSex.MALE
                            },
                            onFeedback = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                    }
                }
                if (SettingsSectionKeys.ABOUT_RYNPACE in visibleSectionKeys) {
                    item(key = SettingsSectionKeys.ABOUT_RYNPACE) {
                        SettingsAboutSection(
                            highlighted = highlightedSectionKey == SettingsSectionKeys.ABOUT_RYNPACE
                        )
                    }
                }
                // 0. AI Coach & Assistants (with Advanced Developer Bridge tucked inside expander)
                if (SettingsSectionKeys.AI_MODELS_BRIDGE in visibleSectionKeys) {
                    item(key = SettingsSectionKeys.AI_MODELS_BRIDGE) {
                        val aiController = LocalAiHubController.current
                        SettingsSectionCard(
                            icon = Icons.Default.AutoAwesome,
                            title = stringResource(R.string.settings_ai_title_friendly),
                            subtitle = stringResource(R.string.settings_ai_subtitle_friendly),
                            highlighted = highlightedSectionKey == SettingsSectionKeys.AI_MODELS_BRIDGE,
                            modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.AI_MODELS_BRIDGE}")
                        ) {
                    AssistantSetup(aiController.onOpenAiHub, onBack)
                    Text(
                        text = buildString {
                            append(contextLabels.getString(R.string.settings_ui_active_bridge,
                                aiController.activeModelLabel ?: contextLabels.getString(R.string.settings_ui_no_model),
                                contextLabels.getString(if (aiController.isBridgeRunning) R.string.settings_ui_running else R.string.settings_ui_stopped)))
                            val pending = aiController.pendingApprovalCount
                            if (pending > 0) {
                                append(" • ")
                                append(contextLabels.getQuantityString(R.plurals.settings_ui_pending, pending, pending))
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                        )
                        var advanced by rememberSaveable { mutableStateOf(false) }
                        TextButton({ advanced = !advanced }) {
                            Text(stringResource(R.string.settings_ai_dev_bridge_expander))
                        }
                        if (advanced) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { aiController.onOpenAiHub(1) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_open_ai_models_btn"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.ui_ai_keys_ollama), maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = { aiController.onOpenAiHub(2) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_open_mcp_bridge_btn"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Default.Hub, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.ui_mcp_api_caps), maxLines = 1)
                        }
                    }
                        }
                }
                }
            }

            // 1. Units & Measurements
            if (SettingsSectionKeys.UNITS_MEASUREMENTS in visibleSectionKeys) {
                item(key = SettingsSectionKeys.UNITS_MEASUREMENTS) {
                    SettingsSectionCard(
                        icon = Icons.Default.Straighten,
                        title = contextLabels.getString(R.string.settings_ui_units_measurements),
                        subtitle = contextLabels.getString(R.string.settings_ui_switch_globally_or_customize_each_measurement),
                        highlighted = highlightedSectionKey == SettingsSectionKeys.UNITS_MEASUREMENTS,
                        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.UNITS_MEASUREMENTS}")
                    ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isAllMetric = prefs.weightUnit == WeightUnit.KG &&
                            prefs.lengthUnit == LengthUnit.CM &&
                            prefs.distanceUnit == DistanceUnit.KM &&
                            prefs.waterUnit == WaterUnit.ML
                        val isAllImperial = prefs.weightUnit == WeightUnit.LB &&
                            prefs.lengthUnit == LengthUnit.IN &&
                            prefs.distanceUnit == DistanceUnit.MI &&
                            prefs.waterUnit == WaterUnit.OZ

                        FilledTonalButton(
                            onClick = {
                                if (prefs.weightUnit != WeightUnit.KG && prefs.activeWorkoutDraftJson.isNotBlank()) {
                                    pendingUnitSwitch = WeightUnit.KG to { prefsRepo.applyUnitSystemPreset(false) }
                                } else {
                                    scope.launch { prefsRepo.applyUnitSystemPreset(false) }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("preset_metric_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (isAllMetric) stringResource(R.string.feature_choice_metric) else stringResource(R.string.feature_choice_metric_preset))
                        }
                        FilledTonalButton(
                            onClick = {
                                if (prefs.weightUnit != WeightUnit.LB && prefs.activeWorkoutDraftJson.isNotBlank()) {
                                    pendingUnitSwitch = WeightUnit.LB to { prefsRepo.applyUnitSystemPreset(true) }
                                } else {
                                    scope.launch { prefsRepo.applyUnitSystemPreset(true) }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("preset_imperial_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (isAllImperial) stringResource(R.string.feature_choice_imperial) else stringResource(R.string.feature_choice_imperial_preset))
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    UnitToggleRow(
                        label = contextLabels.getString(R.string.settings_ui_weight_workouts_body),
                        options = WeightUnit.entries.map { it.label },
                        selectedIndex = WeightUnit.entries.indexOf(prefs.weightUnit),
                        onSelect = { idx ->
                            val targetUnit = WeightUnit.entries[idx]
                            if (targetUnit != prefs.weightUnit && prefs.activeWorkoutDraftJson.isNotBlank()) {
                                pendingUnitSwitch = targetUnit to { prefsRepo.setWeightUnit(targetUnit) }
                            } else {
                                scope.launch { prefsRepo.setWeightUnit(targetUnit) }
                            }
                        }
                    )
                    UnitToggleRow(
                        label = contextLabels.getString(R.string.settings_ui_hydration_water),
                        options = WaterUnit.entries.map { it.label },
                        selectedIndex = WaterUnit.entries.indexOf(prefs.waterUnit),
                        onSelect = { idx ->
                            scope.launch { prefsRepo.setWaterUnit(WaterUnit.entries[idx]) }
                        }
                    )
                    UnitToggleRow(
                        label = contextLabels.getString(R.string.settings_ui_body_measurements),
                        options = LengthUnit.entries.map { it.label },
                        selectedIndex = LengthUnit.entries.indexOf(prefs.lengthUnit),
                        onSelect = { idx ->
                            scope.launch { prefsRepo.setLengthUnit(LengthUnit.entries[idx]) }
                        }
                    )
                    UnitToggleRow(
                        label = contextLabels.getString(R.string.settings_ui_cardio_distance),
                        options = DistanceUnit.entries.map { it.label },
                        selectedIndex = DistanceUnit.entries.indexOf(prefs.distanceUnit),
                        onSelect = { idx ->
                            scope.launch { prefsRepo.setDistanceUnit(DistanceUnit.entries[idx]) }
                        }
                    )
                }
                }
            }

            // 2. Daily Targets (Calories, Macros, Water, Steps)
            if (SettingsSectionKeys.DAILY_TARGETS in visibleSectionKeys) {
                item(key = SettingsSectionKeys.DAILY_TARGETS) {
                    SettingsSectionCard(
                        icon = Icons.Default.Tune,
                        title = contextLabels.getString(R.string.settings_ui_daily_targets),
                        subtitle = contextLabels.getString(R.string.settings_ui_adjust_calories_macros_hydration_and_step),
                        highlighted = highlightedSectionKey == SettingsSectionKeys.DAILY_TARGETS,
                        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.DAILY_TARGETS}")
                    ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = kcalInput,
                            onValueChange = { kcalInput = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.ui_calories_kcal)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = waterInput,
                            onValueChange = { waterInput = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.feature_water_unit, prefs.waterUnit.label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    val stackMacroInputs = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
                    @Composable
                    fun macroFields(fieldModifier: Modifier) {
                        OutlinedTextField(
                            value = proteinInput,
                            onValueChange = { proteinInput = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.ui_protein_g)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = fieldModifier,
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = carbsInput,
                            onValueChange = { carbsInput = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.ui_carbs_g)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = fieldModifier,
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = fatInput,
                            onValueChange = { fatInput = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.ui_fat_g)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = fieldModifier,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                    if (stackMacroInputs) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            macroFields(Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            macroFields(Modifier.weight(1f))
                        }
                    }
                    OutlinedTextField(
                        value = stepGoalInput,
                        onValueChange = { stepGoalInput = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.ui_daily_step_goal)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        onClick = {
                            val steps = stepGoalInput.toIntOrNull() ?: stepGoal
                            val blank = listOf(kcalInput, proteinInput, carbsInput, fatInput, waterInput).all { it.isBlank() }
                            if (!hasSavedTargets && blank) {
                                onSaveStepGoal(steps)
                                scope.launch { snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_step_goal_saved_nutrition_targets_remain_unset)) }
                                return@Button
                            }
                            val kcal = kcalInput.toIntOrNull()
                            val p = proteinInput.toIntOrNull()
                            val c = carbsInput.toIntOrNull()
                            val f = fatInput.toIntOrNull()
                            val water = waterInput.replace(",", ".").toDoubleOrNull()
                            if (kcal == null || kcal <= 0 || p == null || p < 0 || c == null || c < 0 ||
                                f == null || f < 0 || water == null || !water.isFinite() || water <= 0) {
                                scope.launch { snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_check_calories_all_three_macros_and_water_before)) }
                                return@Button
                            }
                            onSaveNutritionTargets(kcal, p, c, f, UnitFormatters.displayToMl(water, prefs.waterUnit))
                            onSaveStepGoal(steps)
                            scope.launch { snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_daily_targets_saved)) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("save_targets_settings_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.ui_save_daily_targets))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { showCalculatorSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("calorie_calculator_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.ui_open_total_daily_energy_expenditure_tdee_macro_calculator))
                        }
                        GlossaryTermHelpButton(term = FitnessTerm.TDEE)
                    }
                }
            }
            }

            // 2b. Dietary Alerts & Training-Day Macro Boost
            if (SettingsSectionKeys.SMART_NUTRITION in visibleSectionKeys) {
                item(key = SettingsSectionKeys.SMART_NUTRITION) {
                    SettingsSectionCard(
                        icon = Icons.Default.HealthAndSafety,
                        title = contextLabels.getString(R.string.settings_ui_smart_nutrition_allergen_alerts),
                        subtitle = contextLabels.getString(R.string.settings_ui_flag_allergens_on_scanned_barcodes_auto),
                        highlighted = highlightedSectionKey == SettingsSectionKeys.SMART_NUTRITION,
                        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.SMART_NUTRITION}")
                    ) {
                    Text(
                        text = stringResource(R.string.ui_barcode_scanner_dietary_allergen_flags),
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DietaryAlertFlag.entries.forEach { flag ->
                            val selected = flag.key in prefs.dietaryAlerts
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    scope.launch { prefsRepo.toggleDietaryAlert(flag.key) }
                                },
                                label = { Text(contextLabels.getString(flag.labelRes())) },
                                modifier = Modifier.testTag("dietary_alert_${flag.key.lowercase()}")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_training_day_calorie_carb_boost),
                        subtitle = contextLabels.getString(R.string.settings_ui_automatically_increase_calorie_carb_targets_on),
                        checked = prefs.trainingDayBoostEnabled,
                        testTag = "settings_training_day_boost_switch",
                        onCheckedChange = { enabled ->
                            scope.launch {
                                prefsRepo.setTrainingDayBoost(
                                    enabled = enabled,
                                    extraKcal = prefs.trainingDayExtraKcal,
                                    extraCarbsG = prefs.trainingDayExtraCarbsG
                                )
                            }
                        }
                    )

                    if (prefs.trainingDayBoostEnabled) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                200 to 40,
                                250 to 50,
                                350 to 70,
                                500 to 100
                            ).forEach { (kcal, carbs) ->
                                val label = stringResource(R.string.settings_ui_boost, stringResource(R.string.tracking_whole_number, kcal), stringResource(R.string.tracking_whole_number, carbs))
                                FilterChip(
                                    selected = prefs.trainingDayExtraKcal == kcal,
                                    onClick = {
                                        scope.launch {
                                            prefsRepo.setTrainingDayBoost(true, kcal, carbs)
                                        }
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
                }
            }

            // 3. Training Defaults
            if (SettingsSectionKeys.WORKOUT_DEFAULTS in visibleSectionKeys) {
                item(key = SettingsSectionKeys.WORKOUT_DEFAULTS) {
                    SettingsSectionCard(
                        icon = Icons.Default.FitnessCenter,
                        title = contextLabels.getString(R.string.settings_ui_workout_defaults),
                        subtitle = contextLabels.getString(R.string.settings_ui_default_rest_timer_and_barbell_plate),
                        highlighted = highlightedSectionKey == SettingsSectionKeys.WORKOUT_DEFAULTS,
                        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.WORKOUT_DEFAULTS}")
                    ) {
                    Text(
                        text = stringResource(R.string.ui_default_rest_timer),
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(60, 90, 120, 180).forEach { sec ->
                            FilterChip(
                                selected = prefs.defaultRestSeconds == sec,
                                onClick = { scope.launch { prefsRepo.setDefaultRestSeconds(sec) } },
                                label = { Text(stringResource(R.string.feature_interval_seconds, sec)) }
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.ui_standard_barbell_weight),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = prefs.defaultBarWeightKg >= 19.0,
                            onClick = { scope.launch { prefsRepo.setDefaultBarWeightKg(20.0) } },
                            label = {
                                Text(if (prefs.weightUnit == WeightUnit.KG) stringResource(R.string.feature_choice_kg_olympic) else stringResource(R.string.feature_choice_lb_olympic))
                            }
                        )
                        FilterChip(
                            selected = prefs.defaultBarWeightKg < 19.0,
                            onClick = { scope.launch { prefsRepo.setDefaultBarWeightKg(15.0) } },
                            label = {
                                Text(if (prefs.weightUnit == WeightUnit.KG) stringResource(R.string.feature_choice_kg_women_s) else stringResource(R.string.feature_choice_lb_women_s))
                            }
                        )
                    }

                    Text(
                        text = stringResource(R.string.ui_3d_exercise_body_model),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = stringResource(R.string.ui_controls_whether_realistic_male_or_female_anatomical_3d_demos),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = prefs.avatarGender == AvatarGender.MALE,
                            onClick = { scope.launch { prefsRepo.setAvatarGender(AvatarGender.MALE) } },
                            label = { Text(stringResource(R.string.ui_male_body)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Male,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_avatar_male")
                        )
                        FilterChip(
                            selected = prefs.avatarGender == AvatarGender.FEMALE,
                            onClick = { scope.launch { prefsRepo.setAvatarGender(AvatarGender.FEMALE) } },
                            label = { Text(stringResource(R.string.ui_female_body)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Female,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_avatar_female")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_timer_stopwatch_vibration_alerts),
                        subtitle = contextLabels.getString(R.string.settings_ui_pulse_on_3_2_1_countdown),
                        checked = prefs.restVibrationEnabled,
                        testTag = "settings_rest_vibration_switch",
                        onCheckedChange = { enabled ->
                            scope.launch { prefsRepo.setRestVibrationEnabled(enabled) }
                        }
                    )

                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_voice_countdown_interval_cues),
                        subtitle = contextLabels.getString(R.string.settings_ui_speak_3_2_1_countdowns_and),
                        checked = prefs.voiceCuesEnabled,
                        testTag = "settings_voice_cues_switch",
                        onCheckedChange = { enabled ->
                            scope.launch { prefsRepo.setVoiceCuesEnabled(enabled) }
                        }
                    )

                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_smart_coaching_prompts_insights),
                        subtitle = contextLabels.getString(R.string.settings_ui_show_progressive_overload_tips_and_weekly),
                        checked = prefs.coachingPromptsEnabled,
                        testTag = "settings_coaching_prompts_switch",
                        onCheckedChange = { enabled ->
                            scope.launch { prefsRepo.setCoachingPromptsEnabled(enabled) }
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_cycle_synced_physiology_mode),
                        subtitle = contextLabels.getString(R.string.settings_ui_optional_hormonal_phase_training_cues_symptom),
                        checked = prefs.cycleTrackingEnabled,
                        testTag = "settings_cycle_tracking_switch",
                        onCheckedChange = { enabled ->
                            scope.launch { prefsRepo.setCycleTracking(enabled, prefs.cycleLengthDays) }
                        }
                    )

                    if (prefs.cycleTrackingEnabled) {
                        Text(
                            text = pluralStringResource(R.plurals.feature_cycle_length, prefs.cycleLengthDays, prefs.cycleLengthDays),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(24, 26, 28, 30, 32, 35).forEach { len ->
                                FilterChip(
                                    selected = prefs.cycleLengthDays == len,
                                    onClick = { scope.launch { prefsRepo.setCycleTracking(true, len) } },
                                    label = { Text(stringResource(R.string.feature_interval_days, len)) }
                                )
                            }
                        }
                    }

                    if (prefs.streakPauseReason.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ProteinEmerald.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.feature_pause_active, prefs.streakPauseReason),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = ProteinEmerald
                                    )
                                    Text(
                                        text = stringResource(R.string.feature_pause_until, prefs.streakPauseUntilDateKey),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = {
                                    scope.launch {
                                        prefsRepo.clearStreakPause()
                                        snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_recovery_pause_ended))
                                    }
                                }) {
                                    Text(stringResource(R.string.ui_end_pause))
                                }
                            }
                        }
                    }
                }
                }
            }

            // 3b. Personal Cloud Backup & Restore (Zero Proprietary Server)
            if (SettingsSectionKeys.BACKUP_RESTORE in visibleSectionKeys) {
                item(key = SettingsSectionKeys.BACKUP_RESTORE) {
                    SettingsSectionCard(
                        icon = Icons.Default.CloudUpload,
                        title = contextLabels.getString(R.string.settings_ui_personal_cloud_backup_restore),
                        subtitle = contextLabels.getString(R.string.settings_ui_keep_a_copy_of_your_health),
                        highlighted = highlightedSectionKey == SettingsSectionKeys.BACKUP_RESTORE,
                        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.BACKUP_RESTORE}")
                    ) {
                    var showFullBackupNote by rememberSaveable { mutableStateOf(false) }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.privacy_backup_storage_disclosure),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (showFullBackupNote) Int.MAX_VALUE else 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("settings_backup_privacy_disclosure")
                        )
                        Text(
                            text = if (showFullBackupNote) stringResource(R.string.privacy_hide_details) else stringResource(R.string.privacy_show_details),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable { showFullBackupNote = !showFullBackupNote }
                                .padding(vertical = 4.dp)
                        )
                    }
                    Button(
                        onClick = { showEncryptPasswordDialog = true },
                        enabled = !isTransferBusy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .testTag("export_full_backup_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ui_save_password_encrypted_backup_recommended))
                    }
                    OutlinedButton(
                        onClick = { picker.launch(SettingsFile.RESTORE, null, null) },
                        enabled = !isTransferBusy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .testTag("restore_full_backup_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(stringResource(R.string.ui_restore_backup)) }
                    TextButton(
                        onClick = { warnReadableBackup = true },
                        enabled = !isTransferBusy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .testTag("export_readable_backup_button")
                    ) { Text(stringResource(R.string.ui_export_readable_json_without_a_password)) }

                    var lanSyncHostUrl by remember { mutableStateOf<String?>(null) }
                    var lanSyncPin by remember { mutableStateOf<String?>(null) }
                    var lanSyncServer by remember { mutableStateOf<app.rynpace.github.data.platform.LocalLanSyncServer?>(null) }
                    var lanSyncNotice by remember { mutableStateOf<String?>(null) }

                    DisposableEffect(Unit) {
                        onDispose {
                            lanSyncServer?.stop()
                            lanSyncServer = null
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val (server, url, pin) = app.rynpace.github.data.platform.LocalLanSyncServer.startForRoomDatabase(context)
                                lanSyncServer = server
                                lanSyncHostUrl = url
                                lanSyncPin = pin
                                lanSyncNotice = null
                            }.onFailure { err ->
                                lanSyncNotice = err.message
                            }
                        },
                        enabled = !isTransferBusy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .testTag("start_local_lan_sync_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(stringResource(R.string.settings_lan_sync_button)) }

                    if (lanSyncHostUrl != null && lanSyncPin != null) {
                        AlertDialog(
                            onDismissRequest = {
                                lanSyncServer?.stop()
                                lanSyncServer = null
                                lanSyncHostUrl = null
                                lanSyncPin = null
                            },
                            title = { Text(stringResource(R.string.settings_lan_sync_title)) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(R.string.settings_lan_sync_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_lan_sync_url_label, lanSyncHostUrl.orEmpty()),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_lan_sync_pin_label, lanSyncPin.orEmpty()),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    lanSyncNotice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        lanSyncServer?.stop()
                                        lanSyncServer = null
                                        lanSyncHostUrl = null
                                        lanSyncPin = null
                                    },
                                ) { Text(stringResource(R.string.settings_lan_sync_stop)) }
                            },
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = stringResource(R.string.ui_spreadsheet_csv_export),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CsvExportScope.entries.forEach { option ->
                            FilterChip(
                                selected = exportScope == option,
                                onClick = { exportScope = option },
                                label = { Text(contextLabels.getString(option.labelRes())) }
                            )
                        }
                    }
                    CsvReview(exportScope, isTransferBusy, onBuildCsvExport)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { startCsvExport(share = false) },
                            enabled = !isTransferBusy,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("export_csv_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.export_csv))
                        }
                        OutlinedButton(
                            onClick = { startCsvExport(share = true) },
                            enabled = !isTransferBusy,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("share_csv_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.share_csv))
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = stringResource(R.string.ui_migrate_from_strong_hevy_or_myfitnesspal),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = stringResource(R.string.ui_bring_your_existing_lifting_history_or_nutrition_diary_into),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                picker.launch(SettingsFile.WORKOUTS, null, null)
                            },
                            enabled = !isTransferBusy,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("import_strong_hevy_csv_btn"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(stringResource(R.string.ui_strong_hevy_csv), maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = {
                                picker.launch(SettingsFile.FOODS, null, null)
                            },
                            enabled = !isTransferBusy,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("import_mfp_csv_btn"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(stringResource(R.string.ui_myfitnesspal_csv), maxLines = 1)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { pasteCsvMode = "WORKOUTS" },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("paste_workouts_csv_btn"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(stringResource(R.string.ui_paste_workout_csv), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { pasteCsvMode = "NUTRITION" },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("paste_nutrition_csv_btn"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(stringResource(R.string.ui_paste_food_csv), maxLines = 1)
                        }
                    }
                }
                }
            }

            // 3c. Health Connect & Wearable Sync (Consolidated from Today tab)
            if (SettingsSectionKeys.HEALTH_CONNECT in visibleSectionKeys) {
                item(key = SettingsSectionKeys.HEALTH_CONNECT) {
                    val hasPartialAccess = !isHealthConnectConnected && healthConnectGrantedCount > 0
                    val hasAnyAccess = isHealthConnectConnected || healthConnectGrantedCount > 0
                    SettingsSectionCard(
                        icon = Icons.Default.Watch,
                        title = contextLabels.getString(R.string.ux_watch),
                        subtitle = healthConnectStatusLabel,
                        highlighted = highlightedSectionKey == SettingsSectionKeys.HEALTH_CONNECT,
                        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.HEALTH_CONNECT}")
                    ) {
                        Text(stringResource(R.string.ux_health_intro))
                    DeviceDiagnostics(prefs, snapshot, hasAnyAccess && !healthDisconnectPending, testSync)
                    if (healthConnectFeedback != null) {
                        val (bgColor, fgColor) = when (healthConnectFeedback.tone) {
                            HealthConnectFeedbackTone.SUCCESS ->
                                MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                            HealthConnectFeedbackTone.WARNING ->
                                MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                            HealthConnectFeedbackTone.ERROR ->
                                MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                            HealthConnectFeedbackTone.INFO ->
                                MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            color = bgColor,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_hc_feedback_banner")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = healthConnectFeedback.title.resolve(contextLabels),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = fgColor
                                )
                                Text(
                                    text = healthConnectFeedback.detail.resolve(contextLabels),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = fgColor
                                )
                            }
                        }
                    }

                    if (!healthDisconnectPending) when (healthConnectAvailability) {
                        HealthConnectAvailability.UNAVAILABLE -> {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_hc_unavailable_notice")
                            ) {
                                Text(
                                    text = stringResource(R.string.ui_health_connect_is_unavailable_on_this_device_requires_android),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            OutlinedButton(
                                onClick = onConnectHealthConnect,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("settings_connect_health_connect_btn"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.ui_check_health_connect_status))
                            }
                        }
                        HealthConnectAvailability.UPDATE_REQUIRED -> {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_hc_update_notice")
                            ) {
                                Text(
                                    text = stringResource(R.string.ui_health_connect_needs_an_update_before_coremetric_can_sync),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val opened = runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Intent.ACTION_VIEW,
                                                    "market://details?id=com.google.android.apps.healthdata".toUri()
                                                )
                                            )
                                        }.isSuccess || runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Intent.ACTION_VIEW,
                                                    "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata".toUri()
                                                )
                                            )
                                        }.isSuccess
                                        if (!opened) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_could_not_open_google_play_for_health_connect))
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_update_health_connect_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(stringResource(R.string.ui_update_provider))
                                }
                                OutlinedButton(
                                    onClick = onRefreshHealthConnectStatus,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_recheck_health_connect_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(stringResource(R.string.ui_re_check))
                                }
                            }
                        }
                        HealthConnectAvailability.AVAILABLE -> {
                            if (!hasAnyAccess) {
                                Button(
                                    onClick = onConnectHealthConnect,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("settings_connect_health_connect_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.ui_connect_health_connect))
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onSyncHealthConnect,
                                        enabled = !isSyncingHealthConnect,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_sync_health_connect_btn"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(if (isSyncingHealthConnect) stringResource(R.string.feature_choice_syncing) else stringResource(R.string.feature_choice_sync_now))
                                    }
                                    FilledTonalButton(
                                        onClick = onPushHealthConnect,
                                        enabled = !isSyncingHealthConnect,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_push_health_connect_btn"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(stringResource(R.string.ui_push_today))
                                    }
                                }
                                if (hasPartialAccess) {
                                    OutlinedButton(
                                        onClick = onConnectHealthConnect,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("settings_grant_remaining_hc_btn"),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(stringResource(R.string.feature_grant_remaining, healthConnectGrantedCount, healthConnectTotalPermissions))
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val opened = runCatching {
                                    context.startActivity(
                                        app.rynpace.github.data.platform.HealthConnectManager.createManageSettingsIntent(context)
                                    )
                                }.isSuccess
                                if (!opened) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_health_connect_settings_are_not_available_on_this))
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_open_hc_app_btn"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.ui_health_connect), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onShowHealthConnectRationale,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("settings_hc_rationale_btn"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Default.HealthAndSafety, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.ui_data_rationale), maxLines = 1)
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        var troubleshooting by rememberSaveable { mutableStateOf(false) }
                        TextButton({ troubleshooting = !troubleshooting }, Modifier.testTag("source_troubleshoot")) {
                            Text(stringResource(R.string.ux_trouble))
                        }
                        if (troubleshooting) {
                    Text(
                        text = stringResource(R.string.ui_wearable_source_priority_deduplication),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = stringResource(R.string.ui_prevents_double_counted_steps_and_overlapping_sleep_intervals_when),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        HealthConnectSourcePriority.entries.forEach { priority ->
                            FilterChip(
                                selected = prefs.healthConnectSourcePriority == priority,
                                onClick = {
                                    scope.launch {
                                        prefsRepo.setHealthConnectSourcePriority(priority)
                                        snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_sync_source_priority, contextLabels.getString(priority.labelRes())))
                                    }
                                },
                                label = { Text(contextLabels.getString(priority.labelRes())) },
                                modifier = Modifier.testTag("hc_priority_${priority.name.lowercase()}")
                            )
                        }
                    }
                        }
                }
                }
            }

            // 4. Notifications & Reminders
            if (SettingsSectionKeys.NOTIFICATIONS_REMINDERS in visibleSectionKeys) {
                item(key = SettingsSectionKeys.NOTIFICATIONS_REMINDERS) {
                    SettingsSectionCard(
                        icon = Icons.Default.NotificationsActive,
                        title = contextLabels.getString(R.string.settings_ui_notifications_reminders),
                        subtitle = contextLabels.getString(R.string.settings_ui_timer_completion_alerts_and_daily_scheduled),
                        highlighted = highlightedSectionKey == SettingsSectionKeys.NOTIFICATIONS_REMINDERS,
                        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.NOTIFICATIONS_REMINDERS}")
                    ) {
                        ReminderControls(prefs, prefsRepo)
                        if (!notifGranted) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (notifPermissionAction == FeaturePermissionAction.OPEN_APP_SETTINGS) {
                                            stringResource(R.string.permission_denied_settings_hint)
                                        } else {
                                            stringResource(R.string.notifications_permission_rationale)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (notifPermissionAction == FeaturePermissionAction.OPEN_APP_SETTINGS) {
                                        OutlinedButton(
                                            onClick = {
                                                PermissionPromptHelper.openAppSettings(
                                                    context = context,
                                                    openNotificationSettings = true
                                                )
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("notifications_open_settings_button"),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(stringResource(R.string.ui_open_notification_settings))
                                        }
                                    }
                                }
                            }
                        }
                        SettingsSwitchRow(
                            title = contextLabels.getString(R.string.settings_ui_enable_notifications),
                            subtitle = contextLabels.getString(R.string.settings_ui_master_switch_for_all_coremetric_alerts),
                            checked = prefs.notificationsEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    prefsRepo.setNotificationsEnabled(enabled)
                                    notificationHelper.syncScheduledReminders(prefs.copy(notificationsEnabled = enabled))
                                    if (enabled && !notificationHelper.hasNotificationPermission()) {
                                        requestNotificationPermissionIfNeeded()
                                    }
                                }
                            }
                        )
                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_rest_hiit_timer_alerts),
                        subtitle = contextLabels.getString(R.string.settings_ui_rest_completion_stays_visible_in_the),
                        checked = prefs.restAlertEnabled && prefs.notificationsEnabled,
                        enabled = prefs.notificationsEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch { prefsRepo.setRestAlertEnabled(enabled) }
                        }
                    )
                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_daily_workout_reminder),
                        subtitle = contextLabels.getString(R.string.settings_ui_scheduled_daily_nudge_to_stay_consistent),
                        checked = prefs.workoutReminderEnabled && prefs.notificationsEnabled,
                        enabled = prefs.notificationsEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                prefsRepo.setWorkoutReminder(enabled, prefs.workoutReminderHour)
                                notificationHelper.syncScheduledReminders(
                                    prefs.copy(workoutReminderEnabled = enabled)
                                )
                            }
                        }
                    )

                    if (prefs.workoutReminderEnabled && prefs.notificationsEnabled) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(7, 12, 17, 18, 19, 20).forEach { hour ->
                                    val label = app.rynpace.github.ui.reminders.reminderTimeText(context, hour, 0)
                                    FilterChip(
                                        selected = prefs.workoutReminderHour == hour,
                                        onClick = {
                                            scope.launch {
                                                prefsRepo.setWorkoutReminder(true, hour)
                                                notificationHelper.syncScheduledReminders(
                                                    prefs.copy(workoutReminderEnabled = true, workoutReminderHour = hour)
                                                )
                                            }
                                        },
                                        label = { Text(label) }
                                    )
                                }
                        }
                    }

                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_hydration_reminders),
                        subtitle = contextLabels.getString(R.string.settings_ui_twice_daily_reminder_to_log_water),
                        checked = prefs.hydrationReminderEnabled && prefs.notificationsEnabled,
                        enabled = prefs.notificationsEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                prefsRepo.setHydrationReminder(enabled)
                                notificationHelper.syncScheduledReminders(
                                    prefs.copy(hydrationReminderEnabled = enabled)
                                )
                            }
                        }
                    )

                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_meal_logging_reminder),
                        subtitle = contextLabels.getString(R.string.settings_ui_midday_check_in_to_keep_your),
                        checked = prefs.mealReminderEnabled && prefs.notificationsEnabled,
                        enabled = prefs.notificationsEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                prefsRepo.setMealReminder(enabled)
                                notificationHelper.syncScheduledReminders(
                                    prefs.copy(mealReminderEnabled = enabled)
                                )
                            }
                        }
                    )

                    TimedSupplementAndFoodRemindersCard(
                        reminders = prefs.customReminders,
                        notificationsMasterEnabled = prefs.notificationsEnabled,
                        embeddedInSection = true,
                        onAddClick = { defaultCat ->
                            editingTimedReminder = null
                            timedReminderDefaultCategory = defaultCat
                            showTimedReminderDialog = true
                        },
                        onEditClick = { existing ->
                            editingTimedReminder = existing
                            timedReminderDefaultCategory = existing.category
                            showTimedReminderDialog = true
                        },
                        onQuickAddPreset = { preset ->
                            scope.launch {
                                val created = CustomTimedReminder(
                                    category = preset.category,
                                    title = preset.title,
                                    note = preset.note,
                                    hour = preset.hour,
                                    minute = preset.minute,
                                    enabled = true
                                )
                                val updated = prefsRepo.upsertCustomReminder(created)
                                notificationHelper.syncScheduledReminders(
                                    prefs.copy(customRemindersJson = CustomReminderCodec.encode(updated))
                                )
                                if (!notificationHelper.hasNotificationPermission()) {
                                    requestNotificationPermissionIfNeeded()
                                }
                                snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_scheduled_at, preset.title, app.rynpace.github.ui.reminders.reminderTimeText(context, preset.hour, preset.minute)))
                            }
                        },
                        onToggleEnabled = { item, enabled ->
                            scope.launch {
                                val updated = prefsRepo.toggleCustomReminder(item.id, enabled)
                                notificationHelper.syncScheduledReminders(
                                    prefs.copy(customRemindersJson = CustomReminderCodec.encode(updated))
                                )
                            }
                        },
                        onDeleteReminder = { item ->
                            scope.launch {
                                val updated = prefsRepo.deleteCustomReminder(item.id)
                                notificationHelper.syncScheduledReminders(
                                    prefs.copy(customRemindersJson = CustomReminderCodec.encode(updated))
                                )
                                snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_removed_reminder, item.title))
                            }
                        },
                        onPreviewAlert = { item ->
                            requestNotificationPermissionIfNeeded("preview/${item.id}")
                        }
                    )

                    OutlinedButton(
                        onClick = {
                            requestNotificationPermissionIfNeeded("test")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("send_test_notification_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.ui_send_test_notification))
                    }
                }
                }
            }

            // 5. Appearance & Dynamic Theme
            if (SettingsSectionKeys.APPEARANCE_THEME in visibleSectionKeys) {
                item(key = SettingsSectionKeys.APPEARANCE_THEME) {
                    SettingsSectionCard(
                        icon = if (isCurrentlyDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                        title = contextLabels.getString(R.string.settings_ui_appearance_dynamic_theme),
                        subtitle = contextLabels.getString(R.string.settings_ui_choose_light_dark_or_system_theme),
                        highlighted = highlightedSectionKey == SettingsSectionKeys.APPEARANCE_THEME,
                        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.APPEARANCE_THEME}")
                    ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.themeMode == mode,
                                onClick = { scope.launch { prefsRepo.setThemeMode(mode) } },
                                label = { Text(contextLabels.getString(mode.labelRes())) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("theme_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_dynamic_wallpaper_colors),
                        subtitle = if (supportsDynamicColor) {
                            contextLabels.getString(R.string.settings_ui_use_material_you_palette_extracted_from)
                        } else {
                            contextLabels.getString(R.string.settings_ui_requires_android_12_or_newer_using)
                        },
                        checked = prefs.dynamicColorEnabled && supportsDynamicColor,
                        enabled = supportsDynamicColor,
                        testTag = "settings_dynamic_color_switch",
                        onCheckedChange = { enabled ->
                            scope.launch { prefsRepo.setDynamicColorEnabled(enabled) }
                        }
                    )
                }
                }
            }

            // 5b. Privacy Lock (PIN / Biometric)
            if (SettingsSectionKeys.PRIVACY_LOCK in visibleSectionKeys) {
                item(key = SettingsSectionKeys.PRIVACY_LOCK) {
                    SettingsSectionCard(
                        icon = Icons.Default.Lock,
                        title = contextLabels.getString(R.string.settings_ui_privacy_app_lock),
                        subtitle = contextLabels.getString(R.string.settings_ui_protect_progress_photos_body_measurements_and),
                        highlighted = highlightedSectionKey == SettingsSectionKeys.PRIVACY_LOCK,
                        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.PRIVACY_LOCK}")
                    ) {
                    SettingsSwitchRow(
                        title = contextLabels.getString(R.string.settings_ui_require_privacy_pin_on_launch),
                        subtitle = if (prefs.privacyLockEnabled && prefs.privacyPinHash.isNotBlank()) {
                            contextLabels.getString(R.string.settings_ui_enabled_pin_or_device_biometric_required)
                        } else {
                            contextLabels.getString(R.string.settings_ui_off_tap_to_create_a_4)
                        },
                        checked = prefs.privacyLockEnabled && prefs.privacyPinHash.isNotBlank(),
                        testTag = "settings_privacy_lock_switch",
                        onCheckedChange = { wantEnable ->
                            if (wantEnable) {
                                if (prefs.privacyPinHash.isBlank()) {
                                    showSetPinDialog = true
                                } else {
                                    scope.launch {
                                        prefsRepo.setPrivacyLockEnabled(true)
                                        snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_privacy_lock_enabled))
                                    }
                                }
                            } else {
                                scope.launch {
                                    prefsRepo.setPrivacyLockEnabled(false)
                                    snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_privacy_lock_disabled))
                                }
                            }
                        }
                    )
                    if (prefs.privacyPinHash.isNotBlank()) {
                        OutlinedButton(
                            onClick = { showSetPinDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("change_privacy_pin_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.ui_change_4_digit_pin))
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_data_flow_summary")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.privacy_data_flow_title),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.feature_bullet, androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.privacy_data_flow_local_default)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.feature_bullet, androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.privacy_data_flow_food_lookup)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.feature_bullet, androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.privacy_data_flow_ai_requests)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.feature_bullet, androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.privacy_data_flow_manual_backups)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                }
            }

            // 6. Permissions Status
            if (SettingsSectionKeys.PERMISSIONS in visibleSectionKeys) {
                item(key = SettingsSectionKeys.PERMISSIONS) {
                    SettingsSectionCard(
                        icon = Icons.Default.Security,
                        title = contextLabels.getString(R.string.settings_ui_permissions),
                        subtitle = contextLabels.getString(R.string.settings_ui_manage_camera_activity_recognition_and_notification),
                        highlighted = highlightedSectionKey == SettingsSectionKeys.PERMISSIONS,
                        modifier = Modifier.testTag("settings_section_${SettingsSectionKeys.PERMISSIONS}")
                    ) {
                        PermissionStatusRow(contextLabels.getString(R.string.settings_ui_camera_barcode_scanner), cameraGranted)
                        PermissionStatusRow(contextLabels.getString(R.string.settings_ui_physical_activity_step_counter), activityGranted)
                        PermissionStatusRow(contextLabels.getString(R.string.settings_ui_notifications_alerts_reminders), notifGranted)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val missing = requiredRuntimePermissions().filter { !isPermissionGranted(context, it) }
                            if (missing.isNotEmpty()) {
                                Button(
                                    onClick = { multiPermLauncher.launch(missing.toTypedArray()) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(stringResource(R.string.ui_grant_missing))
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                    runCatching { context.startActivity(intent) }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.ui_app_settings))
                            }
                        }
                    }
                }
            }
        }
        }
    }

    if (showCalculatorSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCalculatorSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            CalorieCalculatorSheet(
                currentProfile = if (!prefs.hasPersonalDetails) nutritionProfile else nutritionProfile.copy(
                    ageYears = prefs.biometricAgeYears, weightKg = prefs.biometricWeightKg,
                    heightCm = prefs.biometricHeightCm, activityLevel = prefs.biometricActivityLevel,
                    sex = prefs.biometricSex, goalType = prefs.primaryGoal
                ),
                hasPersonalInputs = prefs.hasPersonalDetails || hasSavedTargets,
                onSaveDetails = { w, h, age, sex, activity, goal ->
                    scope.launch {
                        prefsRepo.savePersonalDetails(w, h, age, sex.key, activity.key, goal.key)
                        showCalculatorSheet = false
                        snackbarHostState.showSnackbar(contextLabels.getString(R.string.profile_details_saved))
                    }
                },
                hasSavedTargets = hasSavedTargets,
                weightUnit = prefs.weightUnit,
                lengthUnit = prefs.lengthUnit,
                waterUnit = prefs.waterUnit,
                onApplyTargets = { w, h, age, sex, act, goal, p, c, f ->
                    scope.launch { prefsRepo.savePersonalDetails(w, h, age, sex.key, act.key, goal.key) }
                    onApplyCalculatorTargets(w, h, age, sex, act, goal, p, c, f)
                    showCalculatorSheet = false
                    scope.launch { snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_tdee_macro_targets_updated)) }
                }
            )
        }
    }

    pendingUnitSwitch?.let { (targetUnit, applySwitch) ->
        AlertDialog(
            onDismissRequest = { pendingUnitSwitch = null },
            modifier = Modifier.testTag("active_workout_unit_switch_dialog"),
            title = { Text(stringResource(R.string.ui_active_workout_in_progress)) },
            text = {
                Text(
                    stringResource(R.string.feature_convert_unit_warning, targetUnit.label),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingUnitSwitch = null
                        scope.launch {
                            applySwitch()
                            snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_switched_weight_units_to, targetUnit.label))
                        }
                    },
                    modifier = Modifier.testTag("confirm_unit_switch_btn")
                ) {
                    Text(stringResource(R.string.feature_convert_unit, targetUnit.label))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingUnitSwitch = null },
                    modifier = Modifier.testTag("cancel_unit_switch_btn")
                ) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    pasteCsvMode?.let { mode ->
        var pastedText by remember(mode) { mutableStateOf("") }
        val isWorkouts = mode == "WORKOUTS"
        AlertDialog(
            onDismissRequest = { pasteCsvMode = null },
            title = { Text(if (isWorkouts) stringResource(R.string.feature_choice_paste_strong_hevy_workout_csv) else stringResource(R.string.feature_choice_paste_myfitnesspal_food_csv)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isWorkouts) {
                            contextLabels.getString(R.string.settings_ui_paste_workout_csv)
                        } else {
                            contextLabels.getString(R.string.settings_ui_paste_nutrition_csv)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pastedText,
                        onValueChange = { pastedText = it },
                        minLines = 5,
                        maxLines = 8,
                        placeholder = {
                            Text(
                                if (isWorkouts) "Date,Workout Name,Exercise Name,Weight,Reps\n2026-04-01,Push Day,Barbell Bench Press,80,8"
                                else "Date,Meal,Food,Calories,Protein,Carbs,Fat\n2026-04-01,Lunch,Chicken Rice Bowl,620,48,65,14"
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("paste_csv_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val content = pastedText
                        pasteCsvMode = null
                        requestCsvPreview(isWorkouts = isWorkouts, csv = content)
                    },
                    enabled = pastedText.isNotBlank(),
                    modifier = Modifier.testTag("paste_csv_confirm_btn")
                ) {
                    Text(stringResource(R.string.ui_review_import))
                }
            },
            dismissButton = {
                TextButton(onClick = { pasteCsvMode = null }) { Text(stringResource(R.string.ui_cancel)) }
            }
        )
    }

    if (previewJob != null) {
        AlertDialog(
            onDismissRequest = { previewJob?.cancel() },
            title = { Text(stringResource(R.string.ui_preparing_csv_preview)) },
            text = { Text(stringResource(R.string.ui_checking_rows_and_duplicates_nothing_has_been_saved_yet)) },
            confirmButton = { TextButton(onClick = { previewJob?.cancel() }) { Text(stringResource(R.string.ui_cancel)) } }
        )
    }
    pendingCsvReview?.takeIf { previewJob == null }?.let { review ->
        val typed = review.typedPreview
        if (typed != null) {
            TypedCsvImportReviewDialog(
                preview = typed,
                isImporting = isImportingCsv,
                onRecomputePreview = { mapping, weightUnit, dateOrder ->
                    requestCsvPreview(
                        isWorkouts = review.isWorkouts,
                        csv = review.csvContent,
                        mapping = mapping,
                        weightUnit = weightUnit,
                        dateOrder = dateOrder
                    )
                },
                onConfirmCommit = { handling ->
                    executeCsvImport(
                        isWorkouts = review.isWorkouts,
                        csv = review.csvContent,
                        handling = handling,
                        typedPreview = typed
                    )
                },
                onDismiss = { pendingCsvReview = null }
            )
        } else {
        var selectedHandling by remember(review) { mutableStateOf(CsvDuplicateHandling.SKIP_DUPLICATES) }
        val preview = review.preview
        val itemCount = if (review.isWorkouts) R.plurals.settings_ui_workouts else R.plurals.settings_ui_entries
        AlertDialog(
            onDismissRequest = { if (!isImportingCsv) pendingCsvReview = null },
            title = {
                Text(if (review.isWorkouts) stringResource(R.string.feature_choice_review_workout_csv_import) else stringResource(R.string.feature_choice_review_nutrition_csv_import))
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = stringResource(R.string.feature_detected_format, preview.sourceFormat),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.feature_new_count, contextLabels.getQuantityString(itemCount, preview.newItems, preview.newItems)),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("csv_review_new_count")
                            )
                            Text(
                                text = stringResource(R.string.feature_duplicate_count, preview.duplicateItems),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (preview.duplicateItems > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("csv_review_duplicate_count")
                            )
                            if (preview.uncertainMatchCount > 0) {
                                Text(
                                    text = stringResource(R.string.feature_partial_count, preview.uncertainMatchCount),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CarbsAmber,
                                    modifier = Modifier.testTag("csv_review_uncertain_count")
                                )
                            }
                        }
                    }

                    if (preview.duplicateExamples.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.ui_duplicate_examples),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            preview.duplicateExamples.take(4).forEach { example ->
                                Text(
                                    text = stringResource(R.string.feature_bullet, example),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (preview.uncertainMatchExamples.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.ui_partial_matches_missing_brand_barcode_on_one_side_kept),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = CarbsAmber
                            )
                            preview.uncertainMatchExamples.take(4).forEach { example ->
                                Text(
                                    text = stringResource(R.string.feature_bullet, example),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (preview.duplicateItems > 0) {
                        HorizontalDivider()
                        Text(
                            text = stringResource(R.string.ui_duplicate_handling),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = selectedHandling == CsvDuplicateHandling.SKIP_DUPLICATES,
                                    onClick = { selectedHandling = CsvDuplicateHandling.SKIP_DUPLICATES },
                                    role = Role.RadioButton
                                )
                                .padding(vertical = 8.dp)
                                .testTag("csv_handling_skip_duplicates")
                        ) {
                            RadioButton(
                                selected = selectedHandling == CsvDuplicateHandling.SKIP_DUPLICATES,
                                onClick = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.ui_skip_confirmed_duplicates_recommended),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.feature_import_new, contextLabels.getQuantityString(itemCount, preview.newItems, preview.newItems), preview.duplicateItems),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = selectedHandling == CsvDuplicateHandling.IMPORT_ALL,
                                    onClick = { selectedHandling = CsvDuplicateHandling.IMPORT_ALL },
                                    role = Role.RadioButton
                                )
                                .padding(vertical = 8.dp)
                                .testTag("csv_handling_import_all")
                        ) {
                            RadioButton(
                                selected = selectedHandling == CsvDuplicateHandling.IMPORT_ALL,
                                onClick = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.ui_import_all_rows_including_duplicates),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.feature_import_all, contextLabels.getQuantityString(itemCount, preview.totalCandidateItems, preview.totalCandidateItems)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isImportingCsv,
                    onClick = {
                        executeCsvImport(
                            isWorkouts = review.isWorkouts,
                            csv = review.csvContent,
                            handling = selectedHandling
                        )
                    },
                    modifier = Modifier.testTag("csv_review_confirm_btn")
                ) {
                    Text(if (isImportingCsv) stringResource(R.string.feature_choice_importing) else stringResource(R.string.feature_choice_confirm_import))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isImportingCsv,
                    onClick = { pendingCsvReview = null },
                    modifier = Modifier.testTag("csv_review_cancel_btn")
                ) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
        }
    }

    pendingFamilyPackJson?.let { packJson ->
        AlertDialog(
            onDismissRequest = { pendingFamilyPackJson = null },
            title = { Text(stringResource(R.string.ui_family_pack_detected)) },
            text = {
                Text(
                    stringResource(R.string.ui_this_file_is_a_family_pack_not_a_full)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingFamilyPackJson = null
                        scope.launch {
                            onImportFamilyPackJson(packJson).fold(
                                onSuccess = { groupName ->
                                    snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_imported_family_pack_without_altering_personal_logs, groupName))
                                },
                                onFailure = { err ->
                                    snackbarHostState.showSnackbar(err.localizedMessage ?: contextLabels.getString(R.string.settings_notice_family_pack_import_failed))
                                }
                            )
                        }
                    },
                    modifier = Modifier.testTag("confirm_import_family_pack_btn")
                ) {
                    Text(stringResource(R.string.ui_import_family_pack))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingFamilyPackJson = null }) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    pendingRestoreJson?.let { json ->
        val inspection = pendingRestoreInspection
        val restoreDiff = pendingRestoreDiff
        BackupRestorePreviewDialog(
            document = json,
            inspection = inspection,
            restoreDiff = restoreDiff,
            onConfirmRestore = { allowEmptyBackup ->
                pendingRestoreJson = null
                pendingRestoreInspection = null
                pendingRestoreDiff = null
                activeTransferCoordinator.launchTransfer(
                    kind = DataTransferKind.BACKUP_RESTORE,
                    initialStage = DataTransferStage.COMMITTING,
                    initialMessage = contextLabels.getString(R.string.settings_ui_restoring_backup_atomically_into_local_database),
                    cancellable = false
                ) {
                    val summary = onRestoreBackupJson(json, allowEmptyBackup).getOrThrow()
                    val counts = buildList {
                        add(contextLabels.getString(R.string.settings_ui_workouts_restored, summary.workoutsRestored))
                        add(contextLabels.getString(R.string.settings_ui_food_logs_restored, summary.foodLogsRestored))
                        add(contextLabels.getString(R.string.settings_ui_family_groups_restored, summary.familyGroupsRestored))
                        if (summary.progressPhotosRestored > 0) add(contextLabels.getString(R.string.settings_ui_progress_photos_restored, summary.progressPhotosRestored))
                        if (summary.progressPhotosUnavailable > 0) add(contextLabels.getString(R.string.settings_ui_progress_photos_unavailable, summary.progressPhotosUnavailable))
                    }
                    val restoreMessage = when (summary.preferencesStage) {
                        app.rynpace.github.data.platform.PreferenceRestoreStage.APPLIED -> contextLabels.getString(R.string.settings_ui_backup_restored_settings_applied)
                        app.rynpace.github.data.platform.PreferenceRestoreStage.ABSENT_IN_BACKUP -> contextLabels.getString(R.string.settings_ui_backup_restored_this_older_backup_had)
                        app.rynpace.github.data.platform.PreferenceRestoreStage.SKIPPED_NO_CONTEXT -> contextLabels.getString(R.string.settings_ui_backup_restored_without_settings)
                    }
                    DataTransferCompletion(
                        outcome = if (summary.progressPhotosUnavailable > 0) {
                            DataTransferOutcome.PARTIAL
                        } else {
                            DataTransferOutcome.SUCCESS
                        },
                        headline = if (summary.progressPhotosUnavailable > 0) contextLabels.getString(R.string.settings_ui_partial_restore, restoreMessage) else restoreMessage,
                        sectionCounts = counts,
                        retryHint = if (summary.progressPhotosUnavailable > 0) {
                            contextLabels.getString(R.string.settings_ui_unavailable_progress_photos_can_be_re)
                        } else null
                    )
                }
            },
            onDismiss = {
                pendingRestoreJson = null
                pendingRestoreInspection = null
                pendingRestoreDiff = null
            }
        )
    }

    if (warnReadableBackup) {
        AlertDialog(
            onDismissRequest = { warnReadableBackup = false },
            title = { Text(stringResource(R.string.ui_anyone_with_this_file_can_read_it)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.ui_the_full_json_backup_can_include_your_personal_profile))
                    TextButton(
                        onClick = {
                            warnReadableBackup = false
                            showEncryptPasswordDialog = true
                        },
                        modifier = Modifier.testTag("prefer_encrypted_backup")
                    ) { Text(stringResource(R.string.ui_protect_the_same_backup_with_a_password)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { warnReadableBackup = false },
                    modifier = Modifier.testTag("cancel_plain_backup")) { Text(stringResource(R.string.ui_cancel)) }
            },
            confirmButton = {
                TextButton(
                    enabled = !isTransferBusy,
                    onClick = {
                        warnReadableBackup = false
                        picker.launch(SettingsFile.PLAIN,
                            app.rynpace.github.data.ExportSafetyPolicy.backupExportFilename(
                                dateKey = CoreMetricDomain.todayDateKey(), encrypted = false
                            ), null
                        )
                    },
                    modifier = Modifier.testTag("confirm_plain_backup")
                ) { Text(stringResource(R.string.ui_export_unencrypted_file)) }
            }
        )
    }

    if (showEncryptPasswordDialog) {
        var password by remember { mutableStateOf("") }
        var confirmPassword by remember { mutableStateOf("") }
        var errorText by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showEncryptPasswordDialog = false },
            title = { Text(stringResource(R.string.ui_encrypt_backup_with_password)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.ui_protects_your_backup_using_pbkdf2_sha256_aes_256_gcm),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            errorText = null
                        },
                        label = { Text(stringResource(R.string.ui_backup_password_min_6_chars)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("encrypt_backup_password_input")
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = {
                            confirmPassword = it
                            errorText = null
                        },
                        label = { Text(stringResource(R.string.ui_confirm_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("encrypt_backup_confirm_input")
                    )
                    errorText?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            password.isBlank() || password.length < 6 -> errorText = contextLabels.getString(R.string.settings_ui_use_at_least_6_characters)
                            password != confirmPassword -> errorText = contextLabels.getString(R.string.settings_ui_passwords_do_not_match)
                            else -> {
                                showEncryptPasswordDialog = false
                                picker.launch(SettingsFile.ENCRYPTED,
                                    app.rynpace.github.data.ExportSafetyPolicy.backupExportFilename(
                                        dateKey = CoreMetricDomain.todayDateKey(),
                                        encrypted = true
                                    ), password
                                )
                            }
                        }
                    },
                    modifier = Modifier.testTag("encrypt_backup_confirm_btn")
                ) {
                    Text(stringResource(R.string.ui_encrypt_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEncryptPasswordDialog = false }) { Text(stringResource(R.string.ui_cancel)) }
            }
        )
    }

    if (showTimedReminderDialog) {
        AddEditTimedReminderDialog(
            initialReminder = editingTimedReminder,
            defaultCategory = timedReminderDefaultCategory,
            onDismiss = {
                showTimedReminderDialog = false
                editingTimedReminder = null
            },
            onSave = { saved ->
                showTimedReminderDialog = false
                editingTimedReminder = null
                scope.launch {
                    val updated = prefsRepo.upsertCustomReminder(saved)
                    notificationHelper.syncScheduledReminders(
                        prefs.copy(customRemindersJson = CustomReminderCodec.encode(updated))
                    )
                    if (!notificationHelper.hasNotificationPermission()) {
                        requestNotificationPermissionIfNeeded()
                    }
                    snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_saved_for, saved.title, app.rynpace.github.ui.reminders.reminderTimeText(context, saved.hour, saved.minute)))
                }
            }
        )
    }

    pendingEncryptedRestoreJson?.let { encryptedJson ->
        var unlockPassword by remember(encryptedJson) { mutableStateOf("") }
        var unlockError by remember(encryptedJson) { mutableStateOf<String?>(null) }
        var isDecrypting by remember(encryptedJson) { mutableStateOf(false) }
        var unlockJob by remember(encryptedJson) { mutableStateOf<Job?>(null) }

        DisposableEffect(encryptedJson) {
            onDispose {
                unlockJob?.cancel()
                unlockJob = null
            }
        }

        val cancelAndDismiss = {
            unlockJob?.cancel()
            unlockJob = null
            isDecrypting = false
            pendingEncryptedRestoreJson = null
        }

        AlertDialog(
            onDismissRequest = cancelAndDismiss,
            title = { Text(stringResource(R.string.ui_unlock_encrypted_backup)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.ui_this_coremetric_backup_is_aes_256_encrypted_enter_your),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = unlockPassword,
                        onValueChange = {
                            unlockPassword = it
                            unlockError = null
                        },
                        enabled = !isDecrypting,
                        label = { Text(stringResource(R.string.ui_backup_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("decrypt_backup_password_input")
                    )
                    unlockError?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("decrypt_backup_error_text")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = unlockPassword.isNotBlank() && !isDecrypting,
                    onClick = {
                        isDecrypting = true
                        unlockError = null
                        unlockJob?.cancel()
                        unlockJob = scope.launch {
                            try {
                                val decryptedPreview = BackupRestoreManager.decryptAndInspectBackupJson(
                                    encryptedJson = encryptedJson,
                                    password = unlockPassword
                                )
                                if (pendingEncryptedRestoreJson != encryptedJson) return@launch
                                isDecrypting = false
                                val decryptedInspection = decryptedPreview.inspection
                                decryptedPreview.encryptionMigrationNotice?.let { notice ->
                                    scope.launch { snackbarHostState.showSnackbar(notice) }
                                }
                                when (decryptedInspection.kind) {
                                    BackupFileKind.FAMILY_PACK -> {
                                        pendingEncryptedRestoreJson = null
                                        pendingFamilyPackJson = decryptedPreview.decryptedJson
                                    }
                                    BackupFileKind.FULL_BACKUP -> {
                                        val localSnapshot = runCatching { onInspectLocalBackupSnapshot() }.getOrNull()
                                        pendingEncryptedRestoreJson = null
                                        pendingRestoreInspection = decryptedInspection
                                        pendingRestoreDiff = localSnapshot?.let {
                                            BackupRestoreManager.buildRestoreDiff(it, decryptedInspection)
                                        }
                                        pendingRestoreJson = decryptedPreview.decryptedJson
                                    }
                                    else -> {
                                        unlockError = decryptedInspection.errorMessage
                                            ?: contextLabels.getString(R.string.settings_ui_decrypted_file_is_not_a_valid)
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (err: Throwable) {
                                if (pendingEncryptedRestoreJson == encryptedJson) {
                                    isDecrypting = false
                                    unlockError = err.localizedMessage ?: contextLabels.getString(R.string.settings_ui_incorrect_password)
                                }
                            } finally {
                                unlockJob = null
                            }
                        }
                    },
                    modifier = Modifier.testTag("decrypt_backup_unlock_btn")
                ) {
                    Text(if (isDecrypting) stringResource(R.string.feature_choice_decrypting_checking) else stringResource(R.string.feature_choice_unlock))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = cancelAndDismiss,
                    modifier = Modifier.testTag("decrypt_backup_cancel_btn")
                ) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    if (showSetPinDialog) {
        SetPrivacyPinDialog(
            hasExistingPin = prefs.privacyPinHash.isNotBlank(),
            onDismiss = { showSetPinDialog = false },
            onPinConfirmed = { newPin ->
                showSetPinDialog = false
                scope.launch {
                    prefsRepo.setPrivacyPin(newPin, enableLock = true)
                    snackbarHostState.showSnackbar(contextLabels.getString(R.string.settings_notice_digit_privacy_pin_saved_enabled))
                }
            }
        )
    }
}

internal fun completeNotificationRequest(
    context: android.content.Context,
    action: String, granted: Boolean, reminders: List<CustomTimedReminder>,
    reschedule: () -> Unit, test: () -> Boolean, preview: (CustomTimedReminder) -> Boolean
): String = when {
    !granted -> context.getString(R.string.settings_ui_notifications_are_off_enable_them_in)
    action == "schedule" -> {
        reschedule()
        context.getString(R.string.settings_ui_notification_permission_granted)
    }
    action == "test" -> if (test()) context.getString(R.string.settings_ui_test_notification_sent) else context.getString(R.string.settings_ui_test_notification_unavailable)
    else -> {
        val reminder = reminders.firstOrNull { "preview/${it.id}" == action }
        when {
            reminder == null -> context.getString(R.string.settings_ui_that_reminder_no_longer_exists_select)
            preview(reminder) -> context.getString(R.string.settings_ui_sent_preview_alert_for, reminder.title)
            else -> context.getString(R.string.settings_ui_preview_unavailable_check_notification_settings)
        }
    }
}
