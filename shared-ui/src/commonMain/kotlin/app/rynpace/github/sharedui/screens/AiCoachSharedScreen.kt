package app.rynpace.github.sharedui.screens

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.shared.ai.SharedAiCoachEngine
import app.rynpace.github.shared.ai.SharedAiMessage
import app.rynpace.github.shared.ai.SharedAiProvider
import app.rynpace.github.shared.platform.RynpacePlatformBridge
import app.rynpace.github.shared.store.RynpaceDiaryState
import app.rynpace.github.shared.store.RynpaceDiaryStore
import app.rynpace.github.sharedui.theme.LocalRynpaceColors

/**
 * Full-featured BYOK AI Coach screen shared across iOS and Android Compose Multiplatform.
 * Stores API keys strictly in native Keychain / platform vault (never in JSON backups)
 * and keeps all AI writes behind explicit Approve & Save buttons.
 */
@Composable
fun AiCoachSharedScreen(
    state: RynpaceDiaryState,
    store: RynpaceDiaryStore,
    bridge: RynpacePlatformBridge,
    onClose: () -> Unit,
) {
    val c = LocalRynpaceColors.current
    var selectedProvider by remember(state.aiProviderName) {
        mutableStateOf(SharedAiProvider.fromName(state.aiProviderName))
    }
    var baseUrl by remember(state.aiProviderName, state.aiBaseUrl) {
        mutableStateOf(state.aiBaseUrl.ifBlank { selectedProvider.defaultBaseUrl })
    }
    var modelId by remember(state.aiProviderName, state.aiModelId) {
        mutableStateOf(state.aiModelId.ifBlank { selectedProvider.defaultModel })
    }
    var apiKey by remember {
        mutableStateOf(bridge.readVaultSecret(SharedAiCoachEngine.VAULT_API_KEY_SLOT))
    }
    var showApiKey by remember { mutableStateOf(false) }
    var showSettingsPanel by remember {
        mutableStateOf(apiKey.isBlank() && selectedProvider.requiresApiKey)
    }

    var messages by remember { mutableStateOf<List<SharedAiMessage>>(emptyList()) }
    var nextMsgSeq by remember { mutableIntStateOf(1) }
    var draftPrompt by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    fun persistModelSettings() {
        val cleanKey = apiKey.trim()
        if (cleanKey.isNotEmpty()) {
            bridge.saveVaultSecret(SharedAiCoachEngine.VAULT_API_KEY_SLOT, cleanKey)
        } else {
            bridge.deleteVaultSecret(SharedAiCoachEngine.VAULT_API_KEY_SLOT)
        }
        store.updateAiConfig(
            providerName = selectedProvider.name,
            baseUrl = baseUrl.trim(),
            modelId = modelId.trim(),
        )
    }

    fun sendPrompt(rawPrompt: String, isConnectivityTest: Boolean = false) {
        val prompt = rawPrompt.trim()
        if (prompt.isBlank() || isSending) return
        persistModelSettings()

        val sysPrompt = if (isConnectivityTest) {
            "You are a connectivity test. Reply with exactly: OK"
        } else {
            val snapshot = SharedAiCoachEngine.buildDiarySnapshot(
                state = state,
                shareToday = state.aiShareToday,
                shareWorkouts = state.aiShareWorkouts,
                shareBiometrics = state.aiShareBiometrics,
            )
            SharedAiCoachEngine.buildSystemPrompt(snapshot)
        }

        val specRes = SharedAiCoachEngine.buildHttpSpec(
            provider = selectedProvider,
            rawBaseUrl = baseUrl,
            apiKey = apiKey,
            rawModelId = modelId,
            systemPrompt = sysPrompt,
            history = if (isConnectivityTest) emptyList() else messages,
            userPrompt = prompt,
            maxTokens = if (isConnectivityTest) 256 else 900,
        )
        val spec = specRes.getOrElse { err ->
            statusBanner = err.message ?: "Configure your provider settings first."
            showSettingsPanel = true
            return
        }

        if (!isConnectivityTest) {
            val userMsg = SharedAiMessage(
                id = "u_${nextMsgSeq++}",
                isUser = true,
                content = prompt,
            )
            messages = messages + userMsg
            draftPrompt = ""
        }
        isSending = true
        statusBanner = if (isConnectivityTest) "Testing ${selectedProvider.shortLabel}..." else null

        bridge.performHttpPost(
            url = spec.url,
            headers = spec.headers,
            body = spec.bodyJson,
        ) { outcome ->
            isSending = false
            if (outcome.errorMessage.isNotBlank()) {
                statusBanner = "Network error: ${outcome.errorMessage}"
                return@performHttpPost
            }
            val parsedReply = SharedAiCoachEngine.parseProviderResponse(
                provider = selectedProvider,
                statusCode = outcome.statusCode,
                responseBody = outcome.responseBody,
            )
            parsedReply.fold(
                onSuccess = { replyText ->
                    if (isConnectivityTest) {
                        statusBanner = "Connected to ${selectedProvider.shortLabel} (${modelId.ifBlank { selectedProvider.defaultModel }})."
                        showSettingsPanel = false
                    } else {
                        val msgId = "a_${nextMsgSeq++}"
                        val (cleaned, proposals) = SharedAiCoachEngine.parseProposals(replyText, msgId)
                        val assistantMsg = SharedAiMessage(
                            id = msgId,
                            isUser = false,
                            content = cleaned.ifBlank {
                                if (proposals.isNotEmpty()) "Review and tap Approve below to save to your diary." else "Done."
                            },
                            providerLabel = "${selectedProvider.shortLabel} • ${modelId.ifBlank { selectedProvider.defaultModel }}",
                            proposals = proposals,
                        )
                        messages = messages + assistantMsg
                        statusBanner = null
                    }
                },
                onFailure = { err ->
                    statusBanner = err.message ?: "AI request failed."
                },
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Header bar
        Surface(
            color = c.surface,
            border = BorderStroke(1.dp, c.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "RYNPACE AI COACH",
                        color = c.plasma,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    )
                    Text(
                        text = "${selectedProvider.shortLabel} • ${modelId.ifBlank { selectedProvider.defaultModel }}",
                        color = c.inkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { showSettingsPanel = !showSettingsPanel },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 38.dp),
                    ) {
                        Text(if (showSettingsPanel) "Hide Setup" else "Model", fontSize = 12.sp)
                    }
                    TextButton(
                        onClick = onClose,
                        modifier = Modifier.heightIn(min = 38.dp),
                    ) {
                        Text("Done", color = c.plasma, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showSettingsPanel) {
                item(key = "provider_setup") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = c.surface,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Bring Your Own AI Key (Stored in Device Keychain)",
                                color = c.inkPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(SharedAiProvider.entries) { provider ->
                                    FilterChip(
                                        selected = selectedProvider == provider,
                                        onClick = {
                                            selectedProvider = provider
                                            baseUrl = provider.defaultBaseUrl
                                            modelId = provider.defaultModel
                                        },
                                        label = { Text(provider.shortLabel) },
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = modelId,
                                onValueChange = { modelId = it },
                                label = { Text("Model ID") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = apiKey,
                                onValueChange = { apiKey = it },
                                label = {
                                    Text(if (selectedProvider.requiresApiKey) "${selectedProvider.shortLabel} API Key" else "API Key (Optional)")
                                },
                                singleLine = true,
                                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    TextButton(onClick = { showApiKey = !showApiKey }) {
                                        Text(if (showApiKey) "Hide" else "Show", fontSize = 11.sp)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = baseUrl,
                                onValueChange = { baseUrl = it },
                                label = { Text("Endpoint Base URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { sendPrompt("Ping", isConnectivityTest = true) },
                                    enabled = !isSending,
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("Test Key")
                                }
                                Button(
                                    onClick = {
                                        persistModelSettings()
                                        statusBanner = "Saved ${selectedProvider.shortLabel} settings to Keychain."
                                        showSettingsPanel = false
                                    },
                                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                                ) {
                                    Text("Save", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Context Sharing Scope
            item(key = "context_scope") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "SHARED WITH MODEL",
                        color = c.inkSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = state.aiShareToday,
                                onClick = { store.updateAiConfig(shareToday = !state.aiShareToday) },
                                label = { Text("Today Fuel & Water") },
                            )
                        }
                        item {
                            FilterChip(
                                selected = state.aiShareWorkouts,
                                onClick = { store.updateAiConfig(shareWorkouts = !state.aiShareWorkouts) },
                                label = { Text("Workouts") },
                            )
                        }
                        item {
                            FilterChip(
                                selected = state.aiShareBiometrics,
                                onClick = { store.updateAiConfig(shareBiometrics = !state.aiShareBiometrics) },
                                label = { Text("Weight & Vitals") },
                            )
                        }
                    }
                }
            }

            statusBanner?.let { banner ->
                item(key = "status_banner") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = c.surface,
                        border = BorderStroke(1.dp, c.plasma.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = banner,
                            color = c.inkPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            if (messages.isEmpty()) {
                item(key = "starter_prompts") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = c.surface,
                        border = BorderStroke(1.dp, c.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Quick Coaching Prompts",
                                color = c.inkPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            listOf(
                                "How can I hit my remaining protein target today?",
                                "Log 500 mL water for me right now",
                                "Suggest a 45-minute upper body workout based on my logs",
                            ).forEach { starter ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = c.canvas,
                                    border = BorderStroke(1.dp, c.border),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { sendPrompt(starter) },
                                ) {
                                    Text(
                                        text = starter,
                                        color = c.inkPrimary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (msg.isUser) c.plasma else c.surface,
                        border = if (msg.isUser) null else BorderStroke(1.dp, c.border),
                        modifier = Modifier.fillMaxWidth(0.92f),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = msg.content,
                                color = if (msg.isUser) MaterialTheme.colorScheme.onPrimary else c.inkPrimary,
                                fontSize = 14.sp,
                            )
                            if (!msg.isUser && msg.providerLabel.isNotBlank()) {
                                Text(
                                    text = msg.providerLabel,
                                    color = c.inkSecondary,
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    }

                    // Human-in-the-loop proposal approval cards
                    msg.proposals.forEach { prop ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = c.surface,
                            border = BorderStroke(1.dp, c.plasma.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth(0.92f),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = prop.type.label.uppercase(),
                                    color = c.plasma,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                )
                                Text(
                                    text = prop.title,
                                    color = c.inkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = prop.summary,
                                    color = c.inkSecondary,
                                    fontSize = 12.sp,
                                )
                                if (prop.applied) {
                                    Text(
                                        text = "Approved & saved to diary",
                                        color = c.proteinInk,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                } else {
                                    Button(
                                        onClick = {
                                            val resultMsg = SharedAiCoachEngine.applyProposal(prop, store)
                                            statusBanner = resultMsg
                                            messages = messages.map { m ->
                                                if (m.id != msg.id) m
                                                else m.copy(
                                                    proposals = m.proposals.map { p ->
                                                        if (p.id == prop.id) p.copy(applied = true) else p
                                                    }
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
                                    ) {
                                        Text("Approve & Save", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isSending) {
                item(key = "sending_indicator") {
                    Text(
                        text = "Thinking with ${selectedProvider.shortLabel}...",
                        color = c.inkSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        // Composer bar
        Surface(
            color = c.surface,
            border = BorderStroke(1.dp, c.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draftPrompt,
                    onValueChange = { draftPrompt = it },
                    placeholder = { Text("Ask your AI Coach...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { sendPrompt(draftPrompt) },
                    enabled = draftPrompt.isNotBlank() && !isSending,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.plasma),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Send", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
