package app.rynpace.github.ui.ai

import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore

import app.rynpace.github.ui.confirmRemoval
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.res.stringResource
import app.rynpace.github.R
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.layout.heightIn
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.data.ai.AiChatMessage
import app.rynpace.github.data.ai.AiMessageRole
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.PendingAgentWrite
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.ai.SubscribedAiApp
import app.rynpace.github.data.ai.SubscriptionAiBridge
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.components.ObsidianHeroCard
import app.rynpace.github.ui.components.SegmentedSubTabBar
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.PlasmaCrimsonLight
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiHubScreen(
    viewModel: AiCoachViewModel,
    prefs: UserPreferences,
    initialTab: Int = 0, // 0 = Coach, 1 = Models, 2 = MCP & API, 3 = manual handoff
    onBack: () -> Unit,
    onShowMessage: ((String) -> Unit)? = null
) {
    val aiHubSnackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val showHubMessage: (String) -> Unit = remember(aiHubSnackbarHostState, snackbarScope) {
        { message ->
            if (message.isNotBlank()) {
                snackbarScope.launch {
                    aiHubSnackbarHostState.currentSnackbarData?.dismiss()
                    aiHubSnackbarHostState.showSnackbar(message)
                }
            }
        }
    }
    val handleBack: () -> Unit = remember(aiHubSnackbarHostState, onBack) {
        {
            aiHubSnackbarHostState.currentSnackbarData?.dismiss()
            onBack()
        }
    }

    DisposableEffect(aiHubSnackbarHostState) {
        onDispose {
            aiHubSnackbarHostState.currentSnackbarData?.dismiss()
        }
    }

    BackHandler(onBack = handleBack)

    val vaultState by viewModel.vaultState.collectAsStateWithLifecycle()
    val vaultStorageStatus by viewModel.vaultStorageStatus.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bridgeRuntime by viewModel.bridgeRuntime.collectAsStateWithLifecycle()
    val pendingWrites by viewModel.pendingWrites.collectAsStateWithLifecycle()
    val auditLog by viewModel.auditLog.collectAsStateWithLifecycle()

    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(if (initialTab == 3) 0 else initialTab.coerceIn(0, 2)) }
    var editingPresetType by remember { mutableStateOf<AiProviderType?>(null) }
    var showMealLoggerSheet by rememberSaveable { mutableStateOf(false) }
    var showWorkoutLoggerSheet by rememberSaveable { mutableStateOf(false) }
    var showSplitArchitectSheet by remember { mutableStateOf(false) }
    var showImportReplyDialog by remember { mutableStateOf(false) }
    var importReplyInitialDraft by remember { mutableStateOf("") }
    var connectorWizardApp by rememberSaveable { mutableStateOf<SubscribedAiApp?>(null) }
    var chooseAssistant by rememberSaveable { mutableStateOf(initialTab == 3) }

    androidx.compose.runtime.LaunchedEffect(uiState.pendingSharedReplyDraft) {
        val shared = uiState.pendingSharedReplyDraft
        if (!shared.isNullOrBlank()) {
            selectedTab = 0
            chooseAssistant = false
            importReplyInitialDraft = shared
            showImportReplyDialog = true
            viewModel.consumePendingSharedReply()
        }
    }

    val launchSubscribedHandoff: (SubscribedAiApp, String) -> Unit = { app, request ->
        viewModel.prepareSubscriptionHandoffPrompt(
            app = app,
            userRequest = request,
            prefs = prefs
        ) { fullPrompt ->
            viewModel.selectPreferredSubscribedApp(app)
            val outcome = SubscriptionAiBridge.launchSubscribedApp(context, app, fullPrompt)
            showHubMessage(outcome.label)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(
                hostState = aiHubSnackbarHostState,
                modifier = Modifier.testTag("ai_hub_snackbar_host")
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .widthIn(max = 760.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = handleBack,
                        modifier = Modifier.testTag("ai_hub_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    app.rynpace.github.ui.components.RynpaceMark(Modifier.size(36.dp))
                    Column {
                        val headerTitle = when (selectedTab) {
                            1 -> "Models"
                            2 -> "Connections"
                            else -> "Coach"
                        }
                        val subtitle = when (selectedTab) {
                            1 -> "Optional API keys & local Ollama"
                            2 -> "Private MCP & REST access"
                            else -> vaultState.activeProfile?.let {
                                "Using ${it.name} • ${it.modelId}"
                            } ?: "Offline-ready · Review before sharing"
                        }
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (selectedTab == 0 && uiState.messages.isNotEmpty()) {
                    IconButton(
                        onClick = confirmRemoval("chat", "local chat history", "Provider and assistant copies must be managed separately. Your diary stays unchanged.") { viewModel.clearChat() },
                        modifier = Modifier.testTag("ai_chat_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "Clear Chat",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            val mcpTabLabel = if (pendingWrites.isNotEmpty()) "Connections (${pendingWrites.size})" else "Connections"
            SegmentedSubTabBar(
                tabs = listOf("Coach", "Models", mcpTabLabel),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it }
            )

            Spacer(Modifier.height(8.dp))

            app.rynpace.github.ui.components.RynpaceTabAnimatedContent(
                targetState = selectedTab,
                modifier = Modifier.weight(1f),
                label = "ai_hub_subtabs"
            ) { activeSubTab ->
            when (activeSubTab) {
                0 -> AiCoachChatTab(
                    activeProfile = vaultState.activeProfile,
                    allProfiles = vaultState.profiles,
                    preferredSubscribedApp = vaultState.preferredSubscribedApp,
                    uiState = uiState,
                    pendingWrites = pendingWrites,
                    prefs = prefs,
                    onSelectProfile = { viewModel.selectActiveProfile(it) },
                    onSelectSubscribedApp = { viewModel.selectPreferredSubscribedApp(it) },
                    onAskInSubscribedApp = launchSubscribedHandoff,
                    onOpenImportReplyDialog = {
                        importReplyInitialDraft = ""
                        showImportReplyDialog = true
                    },
                    onOpenConnectorWizard = { app -> connectorWizardApp = app },
                    onQuickSetupProvider = { type ->
                        editingPresetType = type
                        selectedTab = 1
                    },
                    onUpdateContext = { viewModel.updateContextOptions(it) },
                    onSendMessage = { viewModel.sendChatMessage(it, prefs) },
                    onRetryFailedMessage = { viewModel.retryLastFailedMessage(prefs) },
                    onDismissFailure = viewModel::dismissFailedMessage,
                    onApproveWrite = { id -> viewModel.approvePendingWrite(id, showHubMessage, prefsForToolFollowUp = prefs) },
                    onRejectWrite = { id -> viewModel.rejectPendingWrite(id, showHubMessage) },
                    onOpenMealLogger = { showMealLoggerSheet = true },
                    onOpenWorkoutLogger = { showWorkoutLoggerSheet = true },
                    onOpenSplitArchitect = { showSplitArchitectSheet = true }
                )

                1 -> AiModelsStudioTab(
                    vaultState = vaultState,
                    uiState = uiState,
                    vaultStorageStatus = vaultStorageStatus,
                    initialPresetToCreate = editingPresetType,
                    onConsumeInitialPreset = { editingPresetType = null },
                    onResetVaultSecrets = {
                        viewModel.resetProtectedVaultSecrets { msg -> showHubMessage(msg) }
                    },
                    onSaveProfile = { profile ->
                        viewModel.saveProviderProfile(profile) { msg -> showHubMessage(msg) }
                    },
                    onDeleteProfile = { id ->
                        viewModel.deleteProviderProfile(id)
                        showHubMessage("Removed AI profile.")
                    },
                    onSelectActive = { id ->
                        viewModel.selectActiveProfile(id)
                        showHubMessage("Active AI model switched.")
                    },
                    onTestConnection = { viewModel.testProviderConnection(it) },
                    onFetchModels = { viewModel.fetchModelsForProfile(it) },
                    onClearStatus = { viewModel.clearProviderTestStatus() }
                )

                2 -> McpAgentBridgeTab(
                    bridgeConfig = vaultState.bridgeConfig,
                    bridgeRuntime = bridgeRuntime,
                    externalServers = vaultState.externalMcpServers,
                    pendingWrites = pendingWrites,
                    auditLog = auditLog,
                    isDiscoveringMcp = uiState.isDiscoveringMcp,
                    mcpDiscoveryStatus = uiState.mcpDiscoveryStatus,
                    isRunningSelfTest = uiState.isRunningBridgeSelfTest,
                    selfTestStatus = uiState.bridgeSelfTestStatus,
                    diagnosticReport = uiState.bridgeDiagnosticReport,
                    onUpdateBridge = { viewModel.updateBridgeConfig(it) },
                    onSelectExposureMode = { mode -> viewModel.setBridgeExposureMode(mode) },
                    onSaveDomainSettings = { handle, baseDomain, relayUrl, relaySecret, enforceHost, onDone ->
                        viewModel.saveDynamicDomainSettings(
                            rawHandle = handle,
                            rawBaseDomain = baseDomain,
                            rawRelayUrl = relayUrl,
                            enforceHostHeader = enforceHost,
                            rawRelaySecret = relaySecret,
                            onResult = onDone
                        )
                    },
                    onReconnectTunnel = {
                        viewModel.reconnectCloudTunnel()
                        showHubMessage("Reconnecting stateless WSS tunnel...")
                    },
                    onRunSelfTest = { viewModel.runBridgeSelfTest() },
                    onRotateToken = {
                        viewModel.rotateBridgeToken { showHubMessage("Rotated on-device Bearer token.") }
                    },
                    onApproveWrite = { id -> viewModel.approvePendingWrite(id, showHubMessage, prefsForToolFollowUp = prefs) },
                    onRejectWrite = { id -> viewModel.rejectPendingWrite(id, showHubMessage) },
                    onSaveExternalMcp = { server ->
                        viewModel.saveAndDiscoverMcpServer(server) { showHubMessage(it) }
                    },
                    onToggleExternalMcp = { s, enabled -> viewModel.toggleExternalMcpServer(s, enabled) },
                    onDeleteExternalMcp = { id ->
                        viewModel.deleteExternalMcpServer(id)
                        showHubMessage("Removed external MCP server.")
                    },
                    onShowMessage = showHubMessage
                )
            }
            }
        }
    }

    if (showMealLoggerSheet) {
        AiMealLoggerSheet(
            viewModel = viewModel,
            onDismiss = {
                viewModel.clearParsedFoodState()
                showMealLoggerSheet = false
            },
            onOpenModelsSetup = {
                showMealLoggerSheet = false
                selectedTab = 1
            },
            onLogged = { msg ->
                showMealLoggerSheet = false
                showHubMessage(msg)
            }
        )
    }

    if (showWorkoutLoggerSheet) {
        AiWorkoutLoggerSheet(
            viewModel = viewModel,
            prefs = prefs,
            onDismiss = {
                viewModel.clearParsedWorkoutState()
                showWorkoutLoggerSheet = false
            },
            onOpenModelsSetup = {
                showWorkoutLoggerSheet = false
                selectedTab = 1
            },
            onLogged = { msg ->
                showWorkoutLoggerSheet = false
                showHubMessage(msg)
            }
        )
    }

    if (showSplitArchitectSheet) {
        AiSplitArchitectSheet(
            viewModel = viewModel,
            onDismiss = {
                viewModel.clearGeneratedSplit()
                showSplitArchitectSheet = false
            },
            onOpenModelsSetup = {
                showSplitArchitectSheet = false
                selectedTab = 1
            },
            onApplied = { msg ->
                showSplitArchitectSheet = false
                showHubMessage(msg)
            }
        )
    }

    if (chooseAssistant) {
        AlertDialog(
            modifier = Modifier.testTag("handoff_picker"),
            onDismissRequest = { chooseAssistant = false },
            title = { Text(stringResource(R.string.ux_assistant_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.ux_assistant_body))
                    SubscribedAiApp.entries.forEach { app ->
                        OutlinedButton(
                            onClick = {
                                chooseAssistant = false
                                launchSubscribedHandoff(app, "")
                            },
                            modifier = Modifier.fillMaxWidth().testTag("handoff_review_${app.name}")
                        ) { Text(stringResource(R.string.ux_review_with, app.displayName)) }
                    }
                    Text(stringResource(R.string.ux_assistant_reply))
                }
            },
            confirmButton = {
                TextButton({
                    chooseAssistant = false
                    importReplyInitialDraft = ""
                    showImportReplyDialog = true
                }) { Text(stringResource(R.string.ux_import_reply)) }
            },
            dismissButton = {
                TextButton({ chooseAssistant = false }, Modifier.testTag("handoff_cancel")) {
                    Text(stringResource(R.string.ui_cancel))
                }
            }
        )
    }

    if (showImportReplyDialog) {
        ImportSubscriptionReplyDialog(
            initialDraft = importReplyInitialDraft,
            initialApp = vaultState.preferredSubscribedApp,
            onDismiss = {
                showImportReplyDialog = false
                importReplyInitialDraft = ""
            },
            onImport = { rawReply, sourceApp ->
                showImportReplyDialog = false
                importReplyInitialDraft = ""
                viewModel.importSubscriptionReply(rawReply, sourceApp) { msg ->
                    showHubMessage(msg)
                }
            }
        )
    }

    connectorWizardApp?.let { wizardApp ->
        SubscriptionConnectorWizardDialog(
            initialApp = wizardApp,
            bridgeConfig = vaultState.bridgeConfig,
            bridgeRuntime = bridgeRuntime,
            onEnableBridge = {
                viewModel.updateBridgeConfig { it.copy(enabled = true) }
                showHubMessage("Bridge start requested. Check the connection status.")
            },
            onOpenMcpTab = { selectedTab = 2 },
            onLaunchAppWithSnapshot = { app ->
                connectorWizardApp = null
                launchSubscribedHandoff(app, "")
            },
            onCopiedMessage = showHubMessage,
            onDismiss = { connectorWizardApp = null }
        )
    }
}

@Composable
internal fun AiCoachChatTab(
    activeProfile: AiProviderProfile?,
    allProfiles: List<AiProviderProfile>,
    preferredSubscribedApp: SubscribedAiApp,
    uiState: AiHubUiState,
    pendingWrites: List<PendingAgentWrite>,
    prefs: UserPreferences,
    onSelectProfile: (String) -> Unit,
    onSelectSubscribedApp: (SubscribedAiApp) -> Unit,
    onAskInSubscribedApp: (SubscribedAiApp, String) -> Unit,
    onOpenImportReplyDialog: () -> Unit,
    onOpenConnectorWizard: (SubscribedAiApp) -> Unit,
    onQuickSetupProvider: (AiProviderType) -> Unit,
    onUpdateContext: ((app.rynpace.github.data.ai.AiContextOptions) -> app.rynpace.github.data.ai.AiContextOptions) -> Unit,
    onSendMessage: (String) -> Unit,
    onRetryFailedMessage: () -> Unit,
    onDismissFailure: () -> Unit,
    onApproveWrite: (String) -> Unit,
    onRejectWrite: (String) -> Unit,
    onOpenMealLogger: () -> Unit,
    onOpenWorkoutLogger: () -> Unit,
    onOpenSplitArchitect: () -> Unit
) {
    var draftInput by rememberDictationDraft()
    val chat = rememberLazyListState()
    val chatScope = rememberCoroutineScope()
    var followLatest by rememberSaveable { mutableStateOf(true) }
    var review by rememberSaveable { mutableStateOf(false) }
    suspend fun jumpToEnd() {
        if (chat.layoutInfo.totalItemsCount > 0) {
            chat.scrollToItem(chat.layoutInfo.totalItemsCount - 1)
            chat.scrollBy(chat.layoutInfo.viewportSize.height.toFloat())
        }
        followLatest = true
    }
    LaunchedEffect(chat) {
        snapshotFlow { chat.isScrollInProgress to chat.canScrollForward }.collect { (scrolling, more) ->
            if (scrolling) followLatest = !more
            if (!more) followLatest = true
        }
    }
    LaunchedEffect(uiState.messages.lastOrNull()?.id, uiState.isSending, uiState.streamingDraftText.length, uiState.errorMessage) {
        if (followLatest && (uiState.messages.isNotEmpty() || uiState.streamingDraftText.isNotBlank() || uiState.errorMessage != null)) {
            androidx.compose.runtime.withFrameNanos { }
            if (followLatest && !chat.isScrollInProgress) jumpToEnd()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (pendingWrites.isNotEmpty()) {
            Surface(
                onClick = { review = !review },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .heightIn(min = 48.dp)
                    .testTag("chat_pending_decisions")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (review) "Hide approvals" else "Review pending approvals (${pendingWrites.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Icon(
                        imageVector = if (review) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (review) {
                LazyColumn(Modifier.heightIn(max = 210.dp).padding(horizontal = 16.dp)) {
                    items(pendingWrites, key = { it.id }) { write ->
                        PendingWriteApprovalCard(item = write,
                            onApprove = { onApproveWrite(write.id) }, onReject = { onRejectWrite(write.id) })
                    }
                }
            }
        }
        if (remember(chat) { androidx.compose.runtime.derivedStateOf { chat.firstVisibleItemIndex > 0 } }.value) {
            TextButton(
                onClick = {
                    followLatest = false
                    chatScope.launch { chat.scrollToItem(0) }
                },
                modifier = Modifier.padding(horizontal = 12.dp).testTag("coach_sharing_settings")
            ) {
                Text("Review sharing options")
            }
        }
        LazyColumn(
            state = chat,
            modifier = Modifier.weight(1f).testTag("coach_conversation"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "sharing_scope") {
                var sharing by rememberSaveable { mutableStateOf(false) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { sharing = !sharing },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("coach_scope")
                    ) {
                        Text(if (sharing) "Hide sharing options" else "Review sharing options")
                    }
                    if (sharing) {
                    Text("Applies to new requests and assistant handoffs. Saved on this device. Cancel a preview to change the selection. History may repeat older details. Clearing local chat does not delete provider copies.",
                        style = MaterialTheme.typography.bodySmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = uiState.contextOptions.includeTodaySummary,
                                onClick = { onUpdateContext { it.copy(includeTodaySummary = !it.includeTodaySummary) } },
                                label = { Text("Today and targets") },
                                modifier = Modifier.testTag("share_TodaySummary")
                            )
                        }
                        item {
                            FilterChip(
                                selected = uiState.contextOptions.includeRecentWorkouts,
                                onClick = { onUpdateContext { it.copy(includeRecentWorkouts = !it.includeRecentWorkouts) } },
                                label = { Text("Workouts") },
                                modifier = Modifier.testTag("share_RecentWorkouts")
                            )
                        }
                        item {
                            FilterChip(
                                selected = uiState.contextOptions.includeMuscleRecovery,
                                onClick = { onUpdateContext { it.copy(includeMuscleRecovery = !it.includeMuscleRecovery) } },
                                label = { Text("Recovery") },
                                modifier = Modifier.testTag("share_MuscleRecovery")
                            )
                        }
                        item {
                            FilterChip(
                                selected = uiState.contextOptions.includeBiometrics,
                                onClick = { onUpdateContext { it.copy(includeBiometrics = !it.includeBiometrics) } },
                                label = { Text("Body measurements") },
                                modifier = Modifier.testTag("share_Biometrics")
                            )
                        }
                        item {
                            FilterChip(
                                selected = uiState.contextOptions.includeDietaryAlerts,
                                onClick = { onUpdateContext { it.copy(includeDietaryAlerts = !it.includeDietaryAlerts) } },
                                label = { Text("Dietary alerts") },
                                modifier = Modifier.testTag("share_DietaryAlerts")
                            )
                        }
                        item {
                            FilterChip(
                                selected = uiState.contextOptions.includeFavoriteFoods,
                                onClick = { onUpdateContext { it.copy(includeFavoriteFoods = !it.includeFavoriteFoods) } },
                                label = { Text("Favorites for meal plans") },
                                modifier = Modifier.testTag("share_FavoriteFoods")
                            )
                        }
                        item {
                            FilterChip(
                                selected = uiState.contextOptions.includeExternalMcpTools,
                                onClick = { onUpdateContext { it.copy(includeExternalMcpTools = !it.includeExternalMcpTools) } },
                                label = { Text("MCP tools") },
                                modifier = Modifier.testTag("share_ExternalMcpTools")
                            )
                        }
                        item {
                            FilterChip(
                                selected = uiState.contextOptions.includeHistory,
                                onClick = { onUpdateContext { it.copy(includeHistory = !it.includeHistory) } },
                                label = { Text("Chat history") },
                                modifier = Modifier.testTag("share_History")
                            )
                        }
                    }
                    }
                }
            }
            if (activeProfile == null) {
                item {
                    SubscriptionConnectHeroCard(
                        selectedApp = preferredSubscribedApp,
                        lastStatusMessage = uiState.lastSubscriptionHandoffStatus,
                        onSelectApp = onSelectSubscribedApp,
                        onAskInSubscribedApp = onAskInSubscribedApp,
                        onOpenImportReplyDialog = onOpenImportReplyDialog,
                        onOpenConnectorWizard = onOpenConnectorWizard,
                        onQuickSetupApiKeyProvider = onQuickSetupProvider
                    )
                }
            } else {
                // Active Model Switcher + Context Scope Chips
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (allProfiles.size > 1) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(allProfiles, key = { it.id }) { profile ->
                                    FilterChip(
                                        selected = profile.id == activeProfile.id,
                                        onClick = { onSelectProfile(profile.id) },
                                        label = { Text("${profile.name} (${profile.providerType.shortBadge})") }
                                    )
                                }
                            }
                        }

                    }
                }

                // Fast AI Action Shortcuts
                item {
                    val extendedColors = app.rynpace.github.ui.theme.RynpaceTheme.colors
                    val wrapChips = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.35f
                    if (wrapChips) {
                        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                        androidx.compose.foundation.layout.FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AiQuickToolChip(
                                label = "Meal",
                                icon = Icons.Default.CameraAlt,
                                accent = extendedColors.proteinInk,
                                onClick = onOpenMealLogger,
                                modifier = Modifier.testTag("ai_shortcut_meal_photo")
                            )
                            AiQuickToolChip(
                                label = "Log Lift",
                                icon = Icons.Default.FitnessCenter,
                                accent = MaterialTheme.colorScheme.primary,
                                onClick = onOpenWorkoutLogger,
                                modifier = Modifier.testTag("ai_shortcut_log_lift")
                            )
                            AiQuickToolChip(
                                label = "Split Plan",
                                icon = Icons.Default.Schedule,
                                accent = extendedColors.carbsInk,
                                onClick = onOpenSplitArchitect,
                                modifier = Modifier.testTag("ai_shortcut_split_plan")
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AiQuickToolChip(
                                label = "Meal",
                                icon = Icons.Default.CameraAlt,
                                accent = extendedColors.proteinInk,
                                onClick = onOpenMealLogger,
                                modifier = Modifier.weight(1f).testTag("ai_shortcut_meal_photo")
                            )
                            AiQuickToolChip(
                                label = "Log Lift",
                                icon = Icons.Default.FitnessCenter,
                                accent = MaterialTheme.colorScheme.primary,
                                onClick = onOpenWorkoutLogger,
                                modifier = Modifier.weight(1f).testTag("ai_shortcut_log_lift")
                            )
                            AiQuickToolChip(
                                label = "Split Plan",
                                icon = Icons.Default.Schedule,
                                accent = extendedColors.carbsInk,
                                onClick = onOpenSplitArchitect,
                                modifier = Modifier.weight(1f).testTag("ai_shortcut_split_plan")
                            )
                        }
                    }
                }

                // Compact $0 Subscription Bar alongside active BYOK profile
                item {
                    CompactSubscriptionBar(
                        selectedApp = preferredSubscribedApp,
                        onAskInApp = { onAskInSubscribedApp(preferredSubscribedApp, "") },
                        onImportReply = onOpenImportReplyDialog,
                        onOpenWizard = { onOpenConnectorWizard(preferredSubscribedApp) }
                    )
                }
            }

            if (uiState.messages.isEmpty()) {
                item(key = "coach_goals") {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = "Ask Your Coach Anything",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            Text(
                                text = if (activeProfile == null) {
                                    "Draft a prompt for ${preferredSubscribedApp.displayName}, then bring the reply back. Your diary works offline."
                                } else {
                                    "Using ${activeProfile.name}. Review what you share before sending."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val starterPrompts = listOf(
                                "How can I hit my remaining protein target today?",
                                "Which muscles are recovered enough to train today?",
                                "Log 500 mL water for me right now",
                                "Suggest a 4-day Upper/Lower hypertrophy split"
                            )
                            starterPrompts.forEach { prompt ->
                                Surface(
                                    onClick = {
                                        if (activeProfile != null) onSendMessage(prompt)
                                        else draftInput = prompt
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Chat History
            items(uiState.messages, key = { it.id }) { msg ->
                ChatBubbleCard(msg = msg)
            }

            if (uiState.isSending) {
                item(key = "streaming_reply") {
                    if (uiState.streamingDraftText.isNotBlank()) {
                        ChatBubbleCard(
                            msg = AiChatMessage(
                                id = "streaming_preview",
                                role = AiMessageRole.ASSISTANT,
                                content = uiState.streamingDraftText,
                                providerLabel = "Streaming from ${activeProfile?.modelId ?: "AI"}..."
                            )
                        )
                    } else {
                        Row(
                            modifier = Modifier.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = "Thinking with ${activeProfile?.modelId ?: "AI"}...",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            uiState.errorMessage?.let { err ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = FatRose.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, FatRose.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = FatRose,
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.failedPendingUserMessage != null) {
                                TextButton(onClick = onDismissFailure, modifier = Modifier.testTag("chat_dismiss_error")) {
                                    Text("Dismiss")
                                }
                                TextButton(
                                    onClick = onRetryFailedMessage,
                                    modifier = Modifier.testTag("ai_chat_retry_button")
                                ) {
                                    Text("Retry", color = FatRose, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!followLatest && chat.canScrollForward) {
            TextButton(onClick = { chatScope.launch { jumpToEnd() } },
                modifier = Modifier.testTag("chat_jump_to_latest")) {
                Text(if (uiState.failedPendingUserMessage != null) "View failed message" else "Jump to latest")
            }
        }

        // Composer Bar
        var dictationError by remember { mutableStateOf<String?>(null) }
        val launchCoachVoice = rememberVoiceDictationLauncher(
            prompt = "Ask your AI Coach or dictate a meal or workout log",
            onTextRecognized = { spoken ->
                dictationError = null
                draftInput = if (draftInput.isBlank()) spoken else "$draftInput $spoken"
            },
            onUnavailable = { dictationError = it }
        )
        dictationError?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp).testTag("coach_voice_feedback"))
        }
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = draftInput,
                    onValueChange = { dictationError = null; draftInput = it },
                    placeholder = {
                        Text(
                            if (activeProfile != null) "Ask coach or tap Mic to dictate..."
                            else "Draft a prompt for ${preferredSubscribedApp.displayName}…"
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = launchCoachVoice,
                            modifier = Modifier.testTag("ai_chat_voice_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Dictate message with voice",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_chat_input"),
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp)
                )
                val canSend = draftInput.isNotBlank() && !uiState.isSending
                Surface(
                    shape = CircleShape,
                    color = if (canSend) {
                        MaterialTheme.colorScheme.primary
                    } else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    IconButton(
                        onClick = {
                            if (draftInput.isNotBlank() && !uiState.isSending) {
                                val text = draftInput
                                draftInput = ""
                                if (activeProfile != null) {
                                    onSendMessage(text)
                                } else {
                                    onAskInSubscribedApp(preferredSubscribedApp, text)
                                }
                            }
                        },
                        enabled = canSend,
                        modifier = Modifier.testTag("ai_chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (activeProfile != null) {
                                "Send Message"
                            } else {
                                stringResource(R.string.ux_review_with, preferredSubscribedApp.displayName)
                            },
                            tint = if (canSend) {
                                MaterialTheme.colorScheme.onPrimary
                            } else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiQuickToolChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ChatBubbleCard(msg: AiChatMessage) {
    val isUser = msg.role == AiMessageRole.USER
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember(msg.id) { mutableStateOf(false) }
    val formattedText = remember(msg.content, isUser) {
        if (isUser) androidx.compose.ui.text.AnnotatedString(msg.content)
        else formatCoachMarkdown(msg.content)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            border = if (isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 560.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (!isUser && !msg.toolCallSummary.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = HydrationSky.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = msg.toolCallSummary,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = TelemetryMonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = HydrationSky,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(
                        text = formattedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    )
                }
                if (!isUser && msg.providerLabel.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg.providerLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(
                            onClick = {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(msg.content))
                                copied = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = if (copied) "Copied" else "Copy",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun formatCoachMarkdown(raw: String): androidx.compose.ui.text.AnnotatedString {
    val lines = raw.lines()
    return androidx.compose.ui.text.buildAnnotatedString {
        lines.forEachIndexed { idx, line ->
            val trimmed = line.trimStart()
            val isHeading = trimmed.startsWith("### ") || trimmed.startsWith("## ") || trimmed.startsWith("# ")
            val cleanedLine = when {
                trimmed.startsWith("### ") -> trimmed.removePrefix("### ")
                trimmed.startsWith("## ") -> trimmed.removePrefix("## ")
                trimmed.startsWith("# ") -> trimmed.removePrefix("# ")
                trimmed.startsWith("- ") -> "• " + trimmed.removePrefix("- ")
                trimmed.startsWith("* ") -> "• " + trimmed.removePrefix("* ")
                else -> line
            }
            if (isHeading) {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold))
                append(cleanedLine.replace("**", ""))
                pop()
            } else {
                appendInlineMarkdown(cleanedLine)
            }
            if (idx < lines.lastIndex) append("\n")
        }
    }
}

private fun androidx.compose.ui.text.AnnotatedString.Builder.appendInlineMarkdown(line: String) {
    var i = 0
    while (i < line.length) {
        if (line.startsWith("**", i)) {
            val end = line.indexOf("**", i + 2)
            if (end > i + 2) {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold))
                append(line.substring(i + 2, end))
                pop()
                i = end + 2
                continue
            }
        }
        if (line[i] == '`') {
            val end = line.indexOf('`', i + 1)
            if (end > i + 1) {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = TelemetryMonoFontFamily))
                append(line.substring(i + 1, end))
                pop()
                i = end + 1
                continue
            }
        }
        append(line[i])
        i++
    }
}

@Composable
fun PendingWriteApprovalCard(
    item: PendingAgentWrite,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, PlasmaMagenta.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = PlasmaMagenta.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "${item.source} • ${item.actionType.label}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = PlasmaMagenta,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "#${item.id.take(6)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (item.destination.isNotBlank() || item.scope.isNotBlank()) {
                val metaLine = buildString {
                    if (item.destination.isNotBlank()) append("Destination: ${item.destination}")
                    if (item.scope.isNotBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(item.scope)
                    }
                }
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                    color = if (item.actionType == PendingWriteActionType.EXTERNAL_MCP_TOOL) {
                        PlasmaMagenta
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (item.summary.isNotBlank()) {
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            var showFullPayload by remember(item.id) { mutableStateOf(false) }
            val formattedPayload = remember(item.payloadJson) {
                runCatching { org.json.JSONObject(item.payloadJson).toString(2) }.getOrDefault(item.payloadJson)
            }
            val externalEndpointUrl = remember(item.payloadJson, item.actionType) {
                if (item.actionType == PendingWriteActionType.EXTERNAL_MCP_TOOL) {
                    runCatching { org.json.JSONObject(item.payloadJson).optString("endpointUrl") }
                        .getOrNull()?.takeIf { it.isNotBlank() }
                } else null
            }
            if (externalEndpointUrl != null) {
                Text(
                    text = "Endpoint: $externalEndpointUrl",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                    color = PlasmaMagenta,
                    modifier = Modifier.testTag("approval_endpoint_${item.id}")
                )
            }
            TextButton(
                onClick = { showFullPayload = !showFullPayload },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                modifier = Modifier.testTag("toggle_payload_${item.id}")
            ) {
                Text(
                    text = if (showFullPayload) "Hide full payload" else "Inspect full payload (${item.payloadJson.length} chars)",
                    style = MaterialTheme.typography.labelSmall,
                    color = PlasmaMagenta
                )
            }
            if (showFullPayload) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("approval_full_payload_${item.id}")
                ) {
                    Text(
                        text = formattedPayload,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            val approveLabel = when (item.actionType) {
                PendingWriteActionType.EXTERNAL_MCP_TOOL -> "Approve & Run"
                PendingWriteActionType.ADD_GROCERY_ITEMS -> "Approve & Add"
                else -> "Approve & Save"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onReject,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("reject_write_${item.id}"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reject")
                }
                Button(
                    onClick = onApprove,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("approve_write_${item.id}"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(approveLabel)
                }
            }
        }
    }
}
