package app.rynpace.github.ui.ai

import app.rynpace.github.data.ai.AiTransfer
import app.rynpace.github.data.ai.AiRequestMessage
import app.rynpace.github.data.ai.privacyControls
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AgentAuditEntry
import app.rynpace.github.data.ai.AiChatMessage
import app.rynpace.github.data.ai.AiCoachOrchestrator
import app.rynpace.github.data.ai.AiContextOptions
import app.rynpace.github.data.ai.AiGeneratedMealPlan
import app.rynpace.github.data.ai.AiGeneratedSplit
import app.rynpace.github.data.ai.AiMessageRole
import app.rynpace.github.data.ai.AiParsedFoodItem
import app.rynpace.github.data.ai.AiParsedWorkout
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiVaultRepository
import app.rynpace.github.data.ai.AiVaultState
import app.rynpace.github.data.ai.BridgeDiagnosticReport
import app.rynpace.github.data.ai.BridgeExposureMode
import app.rynpace.github.data.ai.BridgeRuntimeState
import app.rynpace.github.data.ai.DomainHandleValidator
import app.rynpace.github.data.ai.ExternalMcpClient
import app.rynpace.github.data.ai.ExternalMcpServerConfig
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.PendingAgentWrite
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.ai.SubscribedAiApp
import app.rynpace.github.data.ai.SubscriptionAiBridge
import app.rynpace.github.data.ai.UnifiedAiProviderClient
import app.rynpace.github.data.ai.VaultStorageException
import app.rynpace.github.data.ai.VaultStorageStatus
import app.rynpace.github.data.network.ScannedFoodProduct
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.WeightUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class AiHubUiState(
    val messages: List<AiChatMessage> = emptyList(),
    val isSending: Boolean = false,
    val streamingDraftText: String = "",
    val contextOptions: AiContextOptions = AiContextOptions(),
    val errorMessage: String? = null,
    val failedPendingUserMessage: String? = null,
    // Provider connection test & model discovery
    val isTestingProvider: Boolean = false,
    val providerTestStatus: String? = null,
    val fetchedModels: List<String> = emptyList(),
    val isFetchingModels: Boolean = false,
    // External MCP discovery & On-Device Dynamic Domain diagnostics
    val isDiscoveringMcp: Boolean = false,
    val mcpDiscoveryStatus: String? = null,
    val isRunningBridgeSelfTest: Boolean = false,
    val bridgeSelfTestStatus: String? = null,
    val bridgeDiagnosticReport: BridgeDiagnosticReport? = null,
    // Contextual AI tools state
    val isParsingFood: Boolean = false,
    val parsedFoodItems: List<AiParsedFoodItem> = emptyList(),
    val foodParseError: String? = null,
    val isParsingWorkout: Boolean = false,
    val parsedWorkout: AiParsedWorkout? = null,
    val workoutParseError: String? = null,
    val isGeneratingSplit: Boolean = false,
    val generatedSplit: AiGeneratedSplit? = null,
    val splitError: String? = null,
    val isAnalyzingWeekly: Boolean = false,
    val weeklyAiReviewText: String? = null,
    val weeklyAiError: String? = null,
    val isAnalyzingBarcode: Boolean = false,
    val barcodeAiBarcode: String? = null,
    val barcodeAiAdvice: String? = null,
    val barcodeAiError: String? = null,
    val isGeneratingMealPlan: Boolean = false,
    val generatedMealPlan: AiGeneratedMealPlan? = null,
    val mealPlanError: String? = null,
    // Subscription AI Connect ($0 Extra API Cost)
    val pendingSharedReplyDraft: String? = null,
    val lastSubscriptionHandoffStatus: String? = null
)

class AiCoachViewModel(
    private val vaultRepository: AiVaultRepository,
    private val providerClient: UnifiedAiProviderClient,
    private val externalMcpClient: ExternalMcpClient,
    private val bridgeServer: LocalMcpRestBridgeServer,
    private val approvalCoordinator: AgentApprovalCoordinator,
    private val orchestrator: AiCoachOrchestrator
) : ViewModel() {

    val vaultState: StateFlow<AiVaultState> = vaultRepository.vaultFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AiVaultState())

    val vaultStorageStatus: StateFlow<VaultStorageStatus> = vaultRepository.storageStatus

    val bridgeRuntime: StateFlow<BridgeRuntimeState> = bridgeServer.runtimeState
    val pendingWrites: StateFlow<List<PendingAgentWrite>> = approvalCoordinator.pendingWrites
    val auditLog: StateFlow<List<AgentAuditEntry>> = approvalCoordinator.auditLog

    private val _uiState = MutableStateFlow(AiHubUiState())
    val uiState: StateFlow<AiHubUiState> = _uiState.asStateFlow()

    private inline fun <T> runSuspendCatching(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (t: Throwable) {
        Result.failure(t)
    }

    init {
        viewModelScope.launch {
            runSuspendCatching { vaultRepository.ensureBridgeTokenInitialized() }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Protected AI vault storage is unavailable.") }
                }
        }
        viewModelScope.launch {
            val savedHistory = runSuspendCatching { vaultRepository.loadChatHistory() }.getOrDefault(emptyList())
            val savedContext = runSuspendCatching { vaultRepository.loadContextOptions() }.getOrNull()
            _uiState.update { current ->
                current.copy(
                    messages = if (current.messages.isEmpty()) savedHistory else current.messages,
                    contextOptions = savedContext ?: current.contextOptions
                )
            }
        }
        viewModelScope.launch {
            vaultRepository.vaultFlow
                .map { it.bridgeConfig }
                .distinctUntilChanged()
                .collect { bridgeConfig ->
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        bridgeServer.applyConfig(bridgeConfig)
                    }
                }
        }
    }

    fun resetProtectedVaultSecrets(onDone: (String) -> Unit = {}) {
        viewModelScope.launch {
            runSuspendCatching { vaultRepository.resetProtectedVaultSecrets() }
                .fold(
                    onSuccess = {
                        _uiState.update { it.copy(errorMessage = null, providerTestStatus = null, messages = emptyList()) }
                        onDone("AI Vault credentials reset. You can re-enter your API keys safely.")
                    },
                    onFailure = { err ->
                        onDone(err.localizedMessage ?: "Could not reset protected AI vault storage.")
                    }
                )
        }
    }

    // --- Provider Profiles ---
    fun saveProviderProfile(profile: AiProviderProfile, onDone: (String) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val saved = vaultRepository.saveProviderProfile(profile, makeActive = true)
                _uiState.update { it.copy(providerTestStatus = null, fetchedModels = emptyList(), errorMessage = null) }
                onDone("Saved ${saved.name}.")
            } catch (err: VaultStorageException) {
                val msg = err.localizedMessage ?: "Protected storage is unavailable. Could not save provider profile."
                _uiState.update { it.copy(providerTestStatus = msg, errorMessage = msg) }
                onDone(msg)
            }
        }
    }

    fun deleteProviderProfile(profileId: String) {
        providerClient.transferReview?.cancel()
        viewModelScope.launch {
            runSuspendCatching { vaultRepository.deleteProviderProfile(profileId) }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Could not update AI vault.") }
                }
        }
    }

    fun selectActiveProfile(profileId: String) {
        providerClient.transferReview?.cancel()
        viewModelScope.launch {
            runSuspendCatching { vaultRepository.setActiveProfile(profileId) }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Could not update active AI profile.") }
                }
        }
    }

    fun testProviderConnection(profile: AiProviderProfile) {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingProvider = true, providerTestStatus = null) }
            val result = providerClient.testConnection(profile)
            _uiState.update {
                it.copy(
                    isTestingProvider = false,
                    providerTestStatus = result.fold(
                        onSuccess = { ok -> "Connected in ${ok.latencyMs} ms (${profile.modelId})" },
                        onFailure = { err -> "Failed: ${err.localizedMessage ?: "connection error"}" }
                    )
                )
            }
        }
    }

    fun fetchModelsForProfile(profile: AiProviderProfile) {
        viewModelScope.launch {
            _uiState.update { it.copy(isFetchingModels = true, providerTestStatus = null) }
            val result = providerClient.fetchAvailableModels(profile)
            _uiState.update {
                result.fold(
                    onSuccess = { models ->
                        it.copy(
                            isFetchingModels = false,
                            fetchedModels = models,
                            providerTestStatus = "Found ${models.size} model(s)."
                        )
                    },
                    onFailure = { err ->
                        it.copy(
                            isFetchingModels = false,
                            providerTestStatus = err.localizedMessage ?: "Could not fetch models."
                        )
                    }
                )
            }
        }
    }

    fun clearProviderTestStatus() {
        _uiState.update { it.copy(providerTestStatus = null, fetchedModels = emptyList()) }
    }

    // --- External MCP Client Servers ---
    fun saveAndDiscoverMcpServer(server: ExternalMcpServerConfig, onResult: (String) -> Unit = {}) {
        if (_uiState.value.isDiscoveringMcp) return
        val isExistingServer = server.id.isNotBlank() &&
            vaultState.value.externalMcpServers.any { it.id == server.id }
        _uiState.update { it.copy(isDiscoveringMcp = true, mcpDiscoveryStatus = null) }
        viewModelScope.launch {
            val result = runCatching {
                val tools = externalMcpClient.discoverTools(server).getOrThrow()
                vaultRepository.saveExternalMcpServer(server.copy(cachedTools = tools))
                "Connected to ${server.name} (${tools.size} tools discovered)."
            }
            val message = result.getOrElse { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                val reason = err.localizedMessage?.takeIf { it.isNotBlank() } ?: "Check the URL and access, then retry."
                if (isExistingServer) {
                    "Could not refresh ${server.name}: $reason Saved settings were preserved."
                } else {
                    "Could not connect to ${server.name}: $reason"
                }
            }
            _uiState.update { it.copy(isDiscoveringMcp = false, mcpDiscoveryStatus = message) }
            onResult(message)
        }
    }

    fun toggleExternalMcpServer(server: ExternalMcpServerConfig, enabled: Boolean) {
        viewModelScope.launch {
            runSuspendCatching { vaultRepository.saveExternalMcpServer(server.copy(enabled = enabled)) }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Could not update AI vault.") }
                }
        }
    }

    fun deleteExternalMcpServer(serverId: String) {
        providerClient.transferReview?.cancel()
        viewModelScope.launch {
            runSuspendCatching { vaultRepository.deleteExternalMcpServer(serverId) }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Could not remove MCP server.") }
                }
        }
    }

    // --- Local & Dynamic Domain MCP & REST Bridge ---
    fun updateBridgeConfig(transform: (LocalBridgeConfig) -> LocalBridgeConfig) {
        viewModelScope.launch {
            val updated = transform(vaultState.value.bridgeConfig)
            runSuspendCatching { vaultRepository.saveBridgeConfig(updated) }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Could not save bridge settings.") }
                }
        }
    }

    fun setBridgeExposureMode(mode: BridgeExposureMode) {
        viewModelScope.launch {
            val current = vaultState.value.bridgeConfig
            runSuspendCatching {
                vaultRepository.saveBridgeConfig(
                    current.copy(
                        exposureMode = mode,
                        enabled = current.enabled && mode == BridgeExposureMode.LOOPBACK,
                        bindLan = false
                    )
                )
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Could not save bridge settings.") }
            }
        }
    }

    fun saveDynamicDomainSettings(
        rawHandle: String,
        rawBaseDomain: String,
        rawRelayUrl: String,
        enforceHostHeader: Boolean,
        rawRelaySecret: String = "",
        onResult: (Result<String>) -> Unit = {}
    ) {
        val handle = DomainHandleValidator.validateHandle(rawHandle).getOrElse { err ->
            onResult(Result.failure(err))
            return
        }
        val baseDomain = DomainHandleValidator.validateBaseDomain(rawBaseDomain).getOrElse { err ->
            onResult(Result.failure(err))
            return
        }
        val relayUrl = DomainHandleValidator.validateRelayGatewayUrl(rawRelayUrl).getOrElse { err ->
            onResult(Result.failure(err))
            return
        }
        if (!LocalBridgeConfig(usernameHandle = handle, baseDomain = baseDomain, relayGatewayUrl = relayUrl).hasRelaySettings) {
            onResult(Result.failure(IllegalArgumentException("Use your own secure relay. The legacy relay is unavailable.")))
            return
        }
        val fullDomain = "$handle.$baseDomain"

        viewModelScope.launch {
            val current = vaultState.value.bridgeConfig
            runSuspendCatching {
                vaultRepository.saveBridgeConfig(
                    current.copy(
                        enabled = false,
                        usernameHandle = handle,
                        baseDomain = baseDomain,
                        relayGatewayUrl = relayUrl,
                        relayRegistrationSecret = rawRelaySecret.trim(),
                        enforceHostHeader = enforceHostHeader,
                        exposureMode = BridgeExposureMode.CLOUD_DOMAIN,
                        bindLan = false
                    )
                )
            }.fold(
                onSuccess = { onResult(Result.success(fullDomain)) },
                onFailure = { err -> onResult(Result.failure(err)) }
            )
        }
    }

    fun reconnectCloudTunnel() {
        bridgeServer.reconnectCloudTunnel()
    }

    fun runBridgeSelfTest() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunningBridgeSelfTest = true,
                    bridgeSelfTestStatus = null,
                    bridgeDiagnosticReport = null
                )
            }
            val report = bridgeServer.runDiagnosticCheck()
            _uiState.update {
                it.copy(
                    isRunningBridgeSelfTest = false,
                    bridgeDiagnosticReport = report,
                    bridgeSelfTestStatus = report.summary
                )
            }
        }
    }

    fun rotateBridgeToken(onRotated: (String) -> Unit = {}) {
        viewModelScope.launch {
            runSuspendCatching { vaultRepository.rotateBridgeBearerToken() }
                .fold(
                    onSuccess = { token -> onRotated(token) },
                    onFailure = { err ->
                        _uiState.update { it.copy(errorMessage = err.localizedMessage ?: "Could not rotate bridge token.") }
                    }
                )
        }
    }

    // --- Human-in-the-Loop Approval Queue ---
    fun approvePendingWrite(
        id: String,
        onMessage: (String) -> Unit = {},
        prefsForToolFollowUp: UserPreferences? = null
    ) {
        viewModelScope.launch {
            val writeSnapshot = approvalCoordinator.getWriteStatus(id)
            val res = approvalCoordinator.approveWrite(id)
            onMessage(
                res.fold(
                    onSuccess = { it },
                    onFailure = { "Could not save: ${it.localizedMessage}" }
                )
            )

            // True multi-turn MCP tool loop: after user approves & runs an external MCP tool,
            // feed its output back to the active Coach model to synthesize a clear reply.
            val toolSummary = res.getOrNull()
            val activeProfile = vaultState.value.activeProfile
            if (toolSummary != null &&
                writeSnapshot?.actionType == PendingWriteActionType.EXTERNAL_MCP_TOOL &&
                prefsForToolFollowUp != null &&
                activeProfile != null &&
                !_uiState.value.isSending
            ) {
                val toolName = runCatching { JSONObject(writeSnapshot.payloadJson).optString("toolName", writeSnapshot.title) }
                    .getOrDefault(writeSnapshot.title)
                val historyNow = _uiState.value.messages
                _uiState.update { it.copy(isSending = true, streamingDraftText = "", errorMessage = null) }
                val followUp = orchestrator.sendToolFollowUpTurn(
                    profile = activeProfile,
                    history = historyNow,
                    toolName = toolName,
                    toolResultSummary = toolSummary,
                    prefs = prefsForToolFollowUp,
                    contextOptions = _uiState.value.contextOptions,
                    externalServers = vaultState.value.externalMcpServers,
                    onStreamDelta = { preview ->
                        _uiState.update { it.copy(streamingDraftText = preview) }
                    }
                )
                followUp.fold(
                    onSuccess = { out ->
                        val replyMsg = AiChatMessage(
                            id = UUID.randomUUID().toString().take(8),
                            role = AiMessageRole.ASSISTANT,
                            content = out.assistantText,
                            providerLabel = "${out.providerLabel} • ${out.latencyMs}ms",
                            proposalIds = out.createdProposalIds,
                            toolCallSummary = out.toolCallSummary ?: "Follow-up from $toolName"
                        )
                        val updated = _uiState.value.messages + replyMsg
                        _uiState.update {
                            it.copy(
                                messages = updated,
                                isSending = false,
                                streamingDraftText = "",
                                errorMessage = out.parseWarning
                            )
                        }
                        runSuspendCatching { vaultRepository.saveChatHistory(updated) }
                    },
                    onFailure = {
                        _uiState.update { it.copy(isSending = false, streamingDraftText = "") }
                    }
                )
            }
        }
    }

    fun rejectPendingWrite(id: String, onMessage: (String) -> Unit = {}) {
        approvalCoordinator.rejectWrite(id)
        onMessage("Proposal rejected.")
    }

    // --- AI Coach Chat ---
    fun updateContextOptions(transform: (AiContextOptions) -> AiContextOptions) {
        providerClient.transferReview?.cancel()
        var persisted: AiContextOptions? = null
        _uiState.update { state ->
            val next = transform(state.contextOptions)
            // History can echo previously shared categories. Require a new opt-in after a scope change.
            val historyOnly = next.copy(includeHistory = state.contextOptions.includeHistory) == state.contextOptions
            val resolved = if (historyOnly) next else next.copy(includeHistory = false)
            persisted = resolved
            state.copy(contextOptions = resolved)
        }
        persisted?.let { toSave ->
            viewModelScope.launch {
                runSuspendCatching { vaultRepository.saveContextOptions(toSave) }
            }
        }
    }

    fun clearChat() {
        providerClient.transferReview?.cancel()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                streamingDraftText = "",
                errorMessage = null,
                failedPendingUserMessage = null,
                lastSubscriptionHandoffStatus = null
            )
        }
        viewModelScope.launch {
            runSuspendCatching { vaultRepository.clearChatHistory() }
        }
    }

    // --- Subscription AI Connect ($0 Extra API Cost: ChatGPT / Claude / Gemini) ---
    fun selectPreferredSubscribedApp(app: SubscribedAiApp) {
        providerClient.transferReview?.cancel()
        viewModelScope.launch {
            vaultRepository.setPreferredSubscribedApp(app)
        }
    }

    fun prepareSubscriptionHandoffPrompt(
        app: SubscribedAiApp,
        userRequest: String,
        prefs: UserPreferences,
        onPromptReady: (String) -> Unit
    ) {
        viewModelScope.launch {
            val selected = _uiState.value.contextOptions
            val snapshot = orchestrator.buildLiveFitnessContext(prefs, selected)
            if (selected != _uiState.value.contextOptions) return@launch
            val cleanReq = userRequest.trim()
            val fullPrompt = SubscriptionAiBridge.buildHandoffPrompt(
                app = app,
                liveFitnessSnapshot = snapshot,
                userRequest = cleanReq
            )
            val transfer = AiTransfer(
                destination = app.displayName, policyUrl = app.privacyControls(), instructions = "",
                messages = listOf(AiRequestMessage(AiMessageRole.USER, fullPrompt)), assistantHandoff = true
            )
            if (providerClient.transferReview?.confirm(transfer) == false) return@launch
            vaultRepository.setPreferredSubscribedApp(app)
            val previewMsg = AiChatMessage(
                id = UUID.randomUUID().toString().take(8),
                role = AiMessageRole.USER,
                content = if (cleanReq.isBlank()) {
                    "Prepared a Rynpace prompt for ${app.displayName} (${app.planBadge})"
                } else {
                    cleanReq
                },
                providerLabel = "Prepared for ${app.displayName}"
            )
            val updated = _uiState.value.messages + previewMsg
            _uiState.update {
                it.copy(
                    messages = updated,
                    errorMessage = null,
                    lastSubscriptionHandoffStatus = "Prompt prepared for ${app.displayName} with your live Rynpace snapshot."
                )
            }
            runSuspendCatching { vaultRepository.saveChatHistory(updated) }
            approvalCoordinator.recordAudit(
                protocol = "SUBSCRIPTION",
                action = "Handoff to ${app.displayName}",
                outcome = "Approved handoff (${fullPrompt.length} chars)"
            )
            onPromptReady(fullPrompt)
        }
    }

    fun receiveSharedAiReply(sharedText: String) {
        val clean = sharedText.trim()
        if (clean.isNotBlank()) {
            _uiState.update { it.copy(pendingSharedReplyDraft = clean) }
        }
    }

    fun consumePendingSharedReply() {
        _uiState.update { it.copy(pendingSharedReplyDraft = null) }
    }

    fun importSubscriptionReply(
        rawReply: String,
        sourceApp: SubscribedAiApp,
        onResult: (String) -> Unit = {}
    ) {
        val parsed = SubscriptionAiBridge.parseExternalReply(rawReply)
        if (parsed.cleanedText.isBlank() && parsed.proposals.isEmpty()) {
            onResult("Paste or share a reply from ${sourceApp.displayName} first.")
            return
        }

        val createdIds = mutableListOf<String>()
        parsed.proposals.forEach { prop ->
            val queued = approvalCoordinator.enqueueWrite(
                source = "${sourceApp.displayName} Subscription",
                actionType = prop.actionType,
                title = prop.title,
                summary = prop.summary,
                payloadJson = prop.payloadJson
            )
            if (queued.id !in createdIds) {
                createdIds.add(queued.id)
            }
        }

        val assistantMsg = AiChatMessage(
            id = UUID.randomUUID().toString().take(8),
            role = AiMessageRole.ASSISTANT,
            content = parsed.cleanedText,
            providerLabel = "${sourceApp.displayName} Subscription • $0 API",
            proposalIds = createdIds,
            toolCallSummary = if (createdIds.isNotEmpty()) {
                "Queued ${createdIds.size} action(s) for approval"
            } else null
        )

        val statusSummary = when {
            createdIds.isNotEmpty() ->
                "Imported ${createdIds.size} action(s) from ${sourceApp.displayName} into Approval Queue!"
            parsed.skippedCount > 0 ->
                "Saved coaching reply. ${parsed.skippedCount} block(s) had invalid formatting and were skipped."
            else ->
                "Saved ${sourceApp.displayName} coaching reply to timeline (no log blocks detected)."
        }

        val updated = _uiState.value.messages + assistantMsg
        _uiState.update {
            it.copy(
                messages = updated,
                pendingSharedReplyDraft = null,
                errorMessage = null,
                lastSubscriptionHandoffStatus = statusSummary
            )
        }
        viewModelScope.launch {
            runSuspendCatching { vaultRepository.saveChatHistory(updated) }
        }
        approvalCoordinator.recordAudit(
            protocol = "SUBSCRIPTION",
            action = "Import from ${sourceApp.displayName}",
            outcome = if (createdIds.isNotEmpty()) "Queued ${createdIds.size} write(s)" else "Coaching text imported"
        )
        onResult(statusSummary)
    }

    fun dismissFailedMessage() {
        _uiState.update { it.copy(failedPendingUserMessage = null, errorMessage = null) }
    }

    fun retryLastFailedMessage(prefs: UserPreferences) {
        val pending = _uiState.value.failedPendingUserMessage ?: return
        sendChatMessage(pending, prefs)
    }

    fun sendChatMessage(text: String, prefs: UserPreferences) {
        if (_uiState.value.isSending) return
        val clean = text.trim()
        if (clean.isBlank()) return
        val profile = vaultState.value.activeProfile
        if (profile == null) {
            _uiState.update { it.copy(errorMessage = "Configure an AI model in AI & Agent Studio first.") }
            return
        }

        val currentMessages = _uiState.value.messages
        val isRetryingTrailingFailedPrompt =
            _uiState.value.failedPendingUserMessage == clean &&
                currentMessages.lastOrNull()?.role == AiMessageRole.USER &&
                currentMessages.lastOrNull()?.content == clean

        val historyBefore = if (isRetryingTrailingFailedPrompt) {
            currentMessages.dropLast(1)
        } else {
            currentMessages
        }
        val nextMessages = if (isRetryingTrailingFailedPrompt) {
            currentMessages
        } else {
            currentMessages + AiChatMessage(
                id = UUID.randomUUID().toString().take(8),
                role = AiMessageRole.USER,
                content = clean
            )
        }

        _uiState.update {
            it.copy(
                messages = nextMessages,
                isSending = true,
                streamingDraftText = "",
                errorMessage = null,
                failedPendingUserMessage = null
            )
        }

        viewModelScope.launch {
            runSuspendCatching { vaultRepository.saveChatHistory(nextMessages) }
            val result = orchestrator.sendCoachTurn(
                profile = profile,
                history = historyBefore,
                userMessage = clean,
                prefs = prefs,
                contextOptions = _uiState.value.contextOptions,
                externalServers = vaultState.value.externalMcpServers,
                onStreamDelta = { preview ->
                    _uiState.update { it.copy(streamingDraftText = preview) }
                }
            )
            result.fold(
                onSuccess = { out ->
                    val replyMsg = AiChatMessage(
                        id = UUID.randomUUID().toString().take(8),
                        role = AiMessageRole.ASSISTANT,
                        content = out.assistantText,
                        providerLabel = "${out.providerLabel} • ${out.latencyMs}ms",
                        proposalIds = out.createdProposalIds,
                        toolCallSummary = out.toolCallSummary
                    )
                    val updated = _uiState.value.messages + replyMsg
                    _uiState.update {
                        it.copy(
                            messages = updated,
                            isSending = false,
                            streamingDraftText = "",
                            errorMessage = out.parseWarning,
                            failedPendingUserMessage = null
                        )
                    }
                    runSuspendCatching { vaultRepository.saveChatHistory(updated) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSending = false,
                            streamingDraftText = "",
                            errorMessage = err.localizedMessage ?: "AI request failed.",
                            failedPendingUserMessage = clean
                        )
                    }
                }
            )
        }
    }

    // --- Feature 2 & 3: NL Food Logger + Vision Photo Macro Estimator ---
    fun parseFoodFromText(description: String, slot: MealSlot) {
        val profile = vaultState.value.activeProfile ?: run {
            _uiState.update { it.copy(foodParseError = "Add an AI model in AI & Agent Studio first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isParsingFood = true, foodParseError = null, parsedFoodItems = emptyList()) }
            val res = orchestrator.parseNaturalLanguageFood(profile, description, slot)
            _uiState.update {
                res.fold(
                    onSuccess = { items -> it.copy(isParsingFood = false, parsedFoodItems = items) },
                    onFailure = { err -> it.copy(isParsingFood = false, foodParseError = err.localizedMessage) }
                )
            }
        }
    }

    fun estimateFoodFromPhoto(imageUri: Uri, hint: String, slot: MealSlot) {
        val profile = vaultState.value.activeProfile ?: run {
            _uiState.update { it.copy(foodParseError = "Add a vision-capable AI model (Gemini, GPT-4.1, Claude, or LLaVA) first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isParsingFood = true, foodParseError = null, parsedFoodItems = emptyList()) }
            val res = orchestrator.estimateMealFromPhoto(profile, imageUri, hint, slot)
            _uiState.update {
                res.fold(
                    onSuccess = { items -> it.copy(isParsingFood = false, parsedFoodItems = items) },
                    onFailure = { err -> it.copy(isParsingFood = false, foodParseError = err.localizedMessage) }
                )
            }
        }
    }

    fun removeParsedFoodItem(index: Int) {
        _uiState.update { state ->
            state.copy(parsedFoodItems = state.parsedFoodItems.filterIndexed { i, _ -> i != index })
        }
    }

    fun clearParsedFoodState() {
        _uiState.update { it.copy(parsedFoodItems = emptyList(), foodParseError = null, isParsingFood = false) }
    }

    fun commitParsedFoodItems(items: List<AiParsedFoodItem>, onDone: (String) -> Unit,
        dateKey: String, slot: MealSlot) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val payload = confirmedMealPayload(items, dateKey, slot)
            val queued = approvalCoordinator.enqueueWrite(
                source = "Fuel AI Logger",
                actionType = PendingWriteActionType.LOG_FOOD,
                title = "Log ${items.size} AI Meal Item(s)",
                summary = "User confirmed in Fuel AI Logger",
                payloadJson = payload
            )
            val res = approvalCoordinator.approveWrite(queued.id)
            clearParsedFoodState()
            onDone(res.getOrElse { it.localizedMessage ?: "Failed to save meal." })
        }
    }

    // --- Feature 2b: NL Workout Logger ---
    fun parseWorkoutFromText(description: String, prefs: UserPreferences) {
        val profile = vaultState.value.activeProfile ?: run {
            _uiState.update { it.copy(workoutParseError = "Add an AI model in AI & Agent Studio first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isParsingWorkout = true, workoutParseError = null, parsedWorkout = null) }
            val res = orchestrator.parseNaturalLanguageWorkout(
                profile = profile,
                workoutDescription = description,
                useImperialWeight = prefs.weightUnit == WeightUnit.LB
            )
            _uiState.update {
                res.fold(
                    onSuccess = { w -> it.copy(isParsingWorkout = false, parsedWorkout = w) },
                    onFailure = { err -> it.copy(isParsingWorkout = false, workoutParseError = err.localizedMessage) }
                )
            }
        }
    }

    fun clearParsedWorkoutState() {
        _uiState.update { it.copy(parsedWorkout = null, workoutParseError = null, isParsingWorkout = false) }
    }

    fun commitParsedWorkout(workout: AiParsedWorkout, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val setsArr = JSONArray()
            workout.sets.forEach { s ->
                setsArr.put(
                    JSONObject()
                        .put("exerciseName", s.exerciseName)
                        .put("muscleGroup", s.muscleGroup)
                        .put("weightKg", s.weightKg)
                        .put("reps", s.reps)
                        .put("setType", s.setType)
                )
            }
            val payload = JSONObject()
                .put("title", workout.title)
                .put("durationMinutes", workout.durationMinutes)
                .put("notes", workout.notes)
                .put("sets", setsArr)
                .toString()
            val queued = approvalCoordinator.enqueueWrite(
                source = "Train AI Logger",
                actionType = PendingWriteActionType.LOG_WORKOUT,
                title = workout.title,
                summary = "${workout.sets.size} sets",
                payloadJson = payload
            )
            val res = approvalCoordinator.approveWrite(queued.id)
            clearParsedWorkoutState()
            onDone(res.getOrElse { it.localizedMessage ?: "Failed to save workout." })
        }
    }

    // --- Feature 4: AI Split Generator & Deep Weekly Review ---
    fun generateWeeklySplit(goal: String, daysPerWeek: Int, equipment: String, sessionMinutes: Int) {
        val profile = vaultState.value.activeProfile ?: run {
            _uiState.update { it.copy(splitError = "Add an AI model in AI & Agent Studio first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingSplit = true, splitError = null, generatedSplit = null) }
            val res = orchestrator.generateWeeklySplit(profile, goal, daysPerWeek, equipment, sessionMinutes)
            _uiState.update {
                res.fold(
                    onSuccess = { split -> it.copy(isGeneratingSplit = false, generatedSplit = split) },
                    onFailure = { err -> it.copy(isGeneratingSplit = false, splitError = err.localizedMessage) }
                )
            }
        }
    }

    fun clearGeneratedSplit() {
        _uiState.update { it.copy(generatedSplit = null, splitError = null, isGeneratingSplit = false) }
    }

    fun applyGeneratedSplit(split: AiGeneratedSplit, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val daysArr = JSONArray()
            split.days.forEach { d ->
                val exArr = JSONArray()
                d.exercises.forEach { ex ->
                    exArr.put(
                        JSONObject()
                            .put("name", ex.name)
                            .put("muscleGroup", ex.muscleGroup)
                            .put("targetSets", ex.targetSets)
                    )
                }
                daysArr.put(
                    JSONObject()
                        .put("dayOfWeek", d.dayOfWeek)
                        .put("routineName", d.routineName)
                        .put("splitTag", d.splitTag)
                        .put("isRestDay", d.isRestDay)
                        .put("exercises", exArr)
                )
            }
            val payload = JSONObject().put("days", daysArr).toString()
            val queued = approvalCoordinator.enqueueWrite(
                source = "AI Split Architect",
                actionType = PendingWriteActionType.APPLY_WEEKLY_SPLIT,
                title = split.title,
                summary = "${split.days.count { !it.isRestDay }} training days",
                payloadJson = payload
            )
            val res = approvalCoordinator.approveWrite(queued.id)
            clearGeneratedSplit()
            onDone(res.getOrElse { it.localizedMessage ?: "Could not apply split." })
        }
    }

    fun runWeeklyDeepReview(
        prefs: UserPreferences,
        contextOverride: AiContextOptions? = null
    ) {
        val profile = vaultState.value.activeProfile ?: run {
            _uiState.update { it.copy(weeklyAiError = "Add an AI model in AI & Agent Studio first.") }
            return
        }
        val currentOpts = _uiState.value.contextOptions
        val effectiveOpts = contextOverride ?: if (
            !currentOpts.includeTodaySummary &&
            !currentOpts.includeRecentWorkouts &&
            !currentOpts.includeMuscleRecovery &&
            !currentOpts.includeBiometrics
        ) {
            // Smart default for Weekly Deep Review so the user actually gets a review of their week,
            // while still presenting the full payload in the AiTransferReview consent dialog before sending.
            currentOpts.copy(
                includeTodaySummary = true,
                includeRecentWorkouts = true,
                includeMuscleRecovery = true,
                includeBiometrics = true
            )
        } else {
            currentOpts
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzingWeekly = true, weeklyAiError = null) }
            val res = orchestrator.generateWeeklyDeepReview(profile, prefs, effectiveOpts)
            _uiState.update {
                res.fold(
                    onSuccess = { out -> it.copy(isAnalyzingWeekly = false, weeklyAiReviewText = out.text) },
                    onFailure = { err -> it.copy(isAnalyzingWeekly = false, weeklyAiError = err.localizedMessage) }
                )
            }
        }
    }

    // --- Feature 5: Smart Barcode Nutrition & Allergen Advisor ---
    fun analyzeBarcodeProduct(
        product: ScannedFoodProduct,
        prefs: UserPreferences,
        remainingCalories: Int?,
        remainingProteinG: Int?,
        contextOverride: AiContextOptions? = null
    ) {
        val profile = vaultState.value.activeProfile ?: run {
            _uiState.update {
                it.copy(
                    barcodeAiBarcode = product.barcode,
                    barcodeAiError = "Add an AI model in AI & Agent Studio first."
                )
            }
            return
        }
        val currentOpts = _uiState.value.contextOptions
        val effectiveOpts = contextOverride ?: if (!currentOpts.includeTodaySummary && !currentOpts.includeDietaryAlerts) {
            // Include remaining budget + dietary alerts for barcode analysis (still reviewed in AiTransferReview).
            currentOpts.copy(includeTodaySummary = true, includeDietaryAlerts = true)
        } else {
            currentOpts
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAnalyzingBarcode = true,
                    barcodeAiBarcode = product.barcode,
                    barcodeAiAdvice = null,
                    barcodeAiError = null
                )
            }
            val res = orchestrator.analyzeBarcodeProduct(profile, product, prefs, remainingCalories, remainingProteinG, effectiveOpts)
            _uiState.update {
                res.fold(
                    onSuccess = { out -> it.copy(isAnalyzingBarcode = false, barcodeAiAdvice = out.text) },
                    onFailure = { err -> it.copy(isAnalyzingBarcode = false, barcodeAiError = err.localizedMessage) }
                )
            }
        }
    }

    fun clearBarcodeAdvice() {
        _uiState.update {
            it.copy(barcodeAiBarcode = null, barcodeAiAdvice = null, barcodeAiError = null, isAnalyzingBarcode = false)
        }
    }

    // --- Feature 6: One-Tap AI Tomorrow Meal Plan Builder ---
    fun generateTomorrowMealPlan(
        prefs: UserPreferences,
        styleTag: String,
        customNote: String = "",
        contextOverride: AiContextOptions? = null
    ) {
        val profile = vaultState.value.activeProfile ?: run {
            _uiState.update { it.copy(mealPlanError = "Add an AI model in AI & Agent Studio first.") }
            return
        }
        val currentOpts = _uiState.value.contextOptions
        val effectiveOpts = contextOverride ?: if (!currentOpts.includeTodaySummary && !currentOpts.includeDietaryAlerts) {
            currentOpts.copy(
                includeTodaySummary = true,
                includeDietaryAlerts = true,
                includeFavoriteFoods = true
            )
        } else {
            currentOpts
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingMealPlan = true, mealPlanError = null, generatedMealPlan = null) }
            val res = orchestrator.generateTomorrowMealPlan(profile, prefs, styleTag, customNote, effectiveOpts)
            _uiState.update {
                res.fold(
                    onSuccess = { plan -> it.copy(isGeneratingMealPlan = false, generatedMealPlan = plan) },
                    onFailure = { err -> it.copy(isGeneratingMealPlan = false, mealPlanError = err.localizedMessage) }
                )
            }
        }
    }

    fun clearGeneratedMealPlan() {
        _uiState.update { it.copy(generatedMealPlan = null, mealPlanError = null, isGeneratingMealPlan = false) }
    }

    fun applyTomorrowMealPlan(
        plan: AiGeneratedMealPlan,
        syncGroceries: Boolean,
        onDone: (String) -> Unit
    ) {
        if (plan.meals.isEmpty()) return
        viewModelScope.launch {
            val itemsArr = JSONArray()
            plan.meals.forEach { item ->
                itemsArr.put(
                    JSONObject()
                        .put("name", item.name)
                        .put("brand", "AI Meal Plan")
                        .put("servingGrams", item.servingGrams)
                        .put("calories", item.calories)
                        .put("proteinG", item.proteinG)
                        .put("carbsG", item.carbsG)
                        .put("fatG", item.fatG)
                        .put("fiberG", item.fiberG)
                        .put("sugarG", item.sugarG)
                        .put("sodiumMg", item.sodiumMg)
                        .put("mealSlot", item.mealSlot)
                )
            }
            val foodPayloadObj = JSONObject()
                .put("dateKey", plan.targetDateKey)
                .put("items", itemsArr)
            val queuedMeals = approvalCoordinator.enqueueWrite(
                source = "AI Meal Planner",
                actionType = PendingWriteActionType.LOG_FOOD,
                title = plan.title,
                summary = "${plan.meals.size} meals for Tomorrow",
                payloadJson = foodPayloadObj.toString()
            )
            val mealRes = approvalCoordinator.approveWrite(queuedMeals.id)

            // Grocery additions are ALWAYS separated into an explicit ADD_GROCERY_ITEMS approval
            // proposal rather than silently bundled inside LOG_FOOD (#170).
            var groceryProposalQueued = false
            if (syncGroceries && plan.groceryIngredients.isNotEmpty()) {
                val grocArr = JSONArray()
                plan.groceryIngredients.forEach { grocArr.put(it) }
                val groceryPayload = JSONObject()
                    .put("items", grocArr)
                    .put("quantityLabel", "Tomorrow's AI Plan")
                    .put("sourceLabel", "AI Meal Plan")
                val (gTitle, gSummary) = LocalMcpRestBridgeServer.describeWriteRequest(
                    PendingWriteActionType.ADD_GROCERY_ITEMS,
                    groceryPayload
                )
                approvalCoordinator.enqueueWrite(
                    source = "AI Meal Planner",
                    actionType = PendingWriteActionType.ADD_GROCERY_ITEMS,
                    title = gTitle,
                    summary = gSummary,
                    payloadJson = groceryPayload.toString()
                )
                groceryProposalQueued = true
            }

            clearGeneratedMealPlan()
            val message = mealRes.fold(
                onSuccess = { base ->
                    if (groceryProposalQueued) {
                        "$base Review and approve the ${plan.groceryIngredients.size} grocery item(s) in AI Hub."
                    } else {
                        base
                    }
                },
                onFailure = { it.localizedMessage ?: "Failed to apply meal plan." }
            )
            onDone(message)
        }
    }

    companion object {
        fun factory(
            vaultRepository: AiVaultRepository,
            providerClient: UnifiedAiProviderClient,
            externalMcpClient: ExternalMcpClient,
            bridgeServer: LocalMcpRestBridgeServer,
            approvalCoordinator: AgentApprovalCoordinator,
            orchestrator: AiCoachOrchestrator
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AiCoachViewModel(
                    vaultRepository = vaultRepository,
                    providerClient = providerClient,
                    externalMcpClient = externalMcpClient,
                    bridgeServer = bridgeServer,
                    approvalCoordinator = approvalCoordinator,
                    orchestrator = orchestrator
                ) as T
            }
        }
    }
}

/** The user-selected destination takes precedence over any model-suggested meal slot. */
internal fun confirmedMealPayload(items: List<AiParsedFoodItem>, dateKey: String, slot: MealSlot): String {
    val arr = JSONArray()
    items.forEach { item ->
        arr.put(
            JSONObject()
                .put("name", item.name)
                .put("servingGrams", item.servingGrams)
                .put("calories", item.calories)
                .put("proteinG", item.proteinG)
                .put("carbsG", item.carbsG)
                .put("fatG", item.fatG)
                .put("fiberG", item.fiberG)
                .put("sugarG", item.sugarG)
                .put("sodiumMg", item.sodiumMg)
                .put("mealSlot", slot.key)
        )
    }
    return JSONObject().put("dateKey", dateKey).put("items", arr).toString()
}
