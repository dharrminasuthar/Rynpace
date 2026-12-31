package app.rynpace.github.ui.ai

import app.rynpace.github.ui.confirmRemoval
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.AiUrlValidator
import app.rynpace.github.data.ai.AiVaultState
import app.rynpace.github.data.ai.VaultStorageStatus
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.PlasmaCrimsonLight
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import java.util.UUID

@Composable
fun AiModelsStudioTab(
    vaultState: AiVaultState,
    uiState: AiHubUiState,
    initialPresetToCreate: AiProviderType?,
    onConsumeInitialPreset: () -> Unit,
    onSaveProfile: (AiProviderProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onSelectActive: (String) -> Unit,
    onTestConnection: (AiProviderProfile) -> Unit,
    onFetchModels: (AiProviderProfile) -> Unit,
    onClearStatus: () -> Unit,
    vaultStorageStatus: VaultStorageStatus = VaultStorageStatus(),
    onResetVaultSecrets: () -> Unit = {}
) {
    var editorDraft by remember { mutableStateOf<AiProviderProfile?>(null) }

    LaunchedEffect(initialPresetToCreate) {
        if (initialPresetToCreate != null) {
            editorDraft = AiProviderProfile(
                id = "",
                name = initialPresetToCreate.displayName,
                providerType = initialPresetToCreate,
                baseUrl = initialPresetToCreate.defaultBaseUrl,
                modelId = initialPresetToCreate.defaultModel,
                supportsVision = initialPresetToCreate.defaultVision
            )
            onConsumeInitialPreset()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
            var showFullDisclosure by rememberSaveable { mutableStateOf(false) }
            val fullDisclosure = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.privacy_ai_models_disclosure)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = inks.proteinInk.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, inks.proteinInk.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = inks.proteinInk, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = fullDisclosure,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = if (showFullDisclosure) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("ai_models_privacy_disclosure")
                        )
                        Text(
                            text = if (showFullDisclosure) "Show less" else "Read full security note",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = inks.proteinInk,
                            modifier = Modifier
                                .clickable { showFullDisclosure = !showFullDisclosure }
                                .padding(vertical = 4.dp)
                        )
                    }
                }
            }
        }

        if (!vaultStorageStatus.isHealthy && !vaultStorageStatus.userMessage.isNullOrBlank()) {
            item {
                val inks = app.rynpace.github.ui.theme.RynpaceTheme.colors
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = inks.fatInk.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, inks.fatInk.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_vault_storage_error_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Protected Storage Action Required",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = inks.fatInk
                        )
                        Text(
                            text = vaultStorageStatus.userMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedButton(
                            onClick = onResetVaultSecrets,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("reset_ai_vault_keys_button"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, inks.fatInk)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = inks.fatInk, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reset AI Vault Credentials", color = inks.fatInk, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Saved Profiles
        if (vaultState.profiles.isNotEmpty()) {
            item {
                Text(
                    text = "SAVED AI MODELS (${vaultState.profiles.size})",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(vaultState.profiles, key = { it.id }) { profile ->
                val isActive = profile.id == vaultState.activeProfileId
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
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
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = profile.name,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isActive) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = ProteinEmerald.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = "Active",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = ProteinEmerald,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${profile.providerType.shortBadge} • ${profile.modelId}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = buildString {
                                        append(profile.baseUrl)
                                        if (profile.supportsVision) append(" • Vision")
                                        if (profile.apiKey.isNotBlank()) append(" • Key saved")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row {
                                IconButton(onClick = {
                                    onClearStatus()
                                    editorDraft = profile
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit Model Profile")
                                }
                                IconButton(onClick = confirmRemoval(profile.id, "AI profile ${profile.name}", "The local key is removed. Another profile may become active. Revoke the key and manage remote data with the provider.") { onDeleteProfile(profile.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Model Profile", tint = FatRose)
                                }
                            }
                        }

                        if (!isActive) {
                            FilledTonalButton(
                                onClick = { onSelectActive(profile.id) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Set as Active Model")
                            }
                        }
                    }
                }
            }
        }

        // Add Provider Presets
        item {
            Text(
                text = "ADD A MODEL PROVIDER",
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(AiProviderType.entries) { type ->
            Card(
                onClick = {
                    onClearStatus()
                    editorDraft = AiProviderProfile(
                        id = "",
                        name = type.displayName,
                        providerType = type,
                        baseUrl = type.defaultBaseUrl,
                        modelId = type.defaultModel,
                        supportsVision = type.defaultVision
                    )
                },
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.testTag("add_provider_${type.name.lowercase()}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = (if (type.requiresApiKey) PlasmaCrimsonLight else ProteinEmerald).copy(alpha = 0.14f)
                    ) {
                        Icon(
                            imageVector = if (type.requiresApiKey) Icons.Default.Key else Icons.Default.Hub,
                            contentDescription = null,
                            tint = if (type.requiresApiKey) PlasmaCrimsonLight else ProteinEmerald,
                            modifier = Modifier.padding(10.dp).size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = type.displayName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = type.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.Add, contentDescription = "Configure ${type.displayName}", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    editorDraft?.let { initial ->
        ProviderProfileEditorDialog(
            initial = initial,
            uiState = uiState,
            onDismiss = {
                onClearStatus()
                editorDraft = null
            },
            onTestConnection = onTestConnection,
            onFetchModels = onFetchModels,
            onSave = { saved ->
                onSaveProfile(saved)
                editorDraft = null
            }
        )
    }
}

@Composable
private fun ProviderProfileEditorDialog(
    initial: AiProviderProfile,
    uiState: AiHubUiState,
    onDismiss: () -> Unit,
    onTestConnection: (AiProviderProfile) -> Unit,
    onFetchModels: (AiProviderProfile) -> Unit,
    onSave: (AiProviderProfile) -> Unit
) {
    val hasExistingSavedKey = initial.id.isNotBlank() && initial.apiKey.isNotBlank()
    var name by remember(initial) { mutableStateOf(initial.name) }
    var baseUrl by remember(initial) { mutableStateOf(initial.baseUrl) }
    var modelId by remember(initial) { mutableStateOf(initial.modelId) }
    var apiKey by remember(initial) { mutableStateOf(if (hasExistingSavedKey) "" else initial.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var supportsVision by remember(initial) { mutableStateOf(initial.supportsVision) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val sameSavedEndpoint = hasExistingSavedKey &&
        baseUrl.trim().trimEnd('/') == initial.baseUrl.trim().trimEnd('/')
    val effectiveApiKey = apiKey.trim().ifEmpty {
        if (sameSavedEndpoint) initial.apiKey else ""
    }

    val draftProfile = AiProviderProfile(
        id = initial.id.ifBlank { UUID.randomUUID().toString() },
        name = name.trim().ifBlank { initial.providerType.displayName },
        providerType = initial.providerType,
        baseUrl = baseUrl.trim(),
        modelId = modelId.trim(),
        apiKey = effectiveApiKey,
        supportsVision = supportsVision
    )

    var modelSearchQuery by remember(initial) { mutableStateOf("") }
    val allModelSuggestions = (uiState.fetchedModels + initial.providerType.curatedModels).distinct()
    val filteredModels = remember(allModelSuggestions, modelSearchQuery) {
        val q = modelSearchQuery.trim()
        if (q.isBlank()) allModelSuggestions
        else allModelSuggestions.filter { it.contains(q, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial.id.isBlank()) "Connect ${initial.providerType.displayName}" else "Edit ${initial.name}",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        validationError = null
                    },
                    label = { Text("Endpoint Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_base_url_input")
                )
                if (initial.providerType == AiProviderType.OLLAMA || initial.providerType == AiProviderType.LM_STUDIO) {
                    Text(
                        text = "Tip: Use https:// for a LAN or remote PC (e.g. via a local TLS proxy), or plain http:// on loopback (http://127.0.0.1:11434, http://localhost:11434, or http://10.0.2.2:11434 on an emulator).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        validationError = null
                    },
                    label = {
                        Text(
                            when {
                                hasExistingSavedKey -> "Replace API Key (Optional)"
                                initial.providerType.requiresApiKey -> "Your API Key"
                                else -> "API Key (Optional for Local)"
                            }
                        )
                    },
                    supportingText = if (hasExistingSavedKey) {
                        {
                            Text("Leave blank to keep the saved key for this URL. Changing the endpoint URL requires re-entering a key.")
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showKey) "Hide API Key" else "Show API Key"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("provider_api_key_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text("Model ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("provider_model_id_input")
                    )
                    FilledTonalButton(
                        onClick = { onFetchModels(draftProfile) },
                        enabled = !uiState.isFetchingModels,
                        modifier = Modifier.height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        if (uiState.isFetchingModels) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Fetch Models", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (allModelSuggestions.size > 6) {
                    OutlinedTextField(
                        value = modelSearchQuery,
                        onValueChange = { modelSearchQuery = it },
                        label = { Text("Filter ${allModelSuggestions.size} models") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("provider_model_search_input")
                    )
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filteredModels.take(40)) { suggestion ->
                        FilterChip(
                            selected = modelId == suggestion,
                            onClick = { modelId = suggestion },
                            label = { Text(suggestion, maxLines = 1) }
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = supportsVision, role = Role.Switch) { supportsVision = it },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Supports Vision (Meal Photos)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Enable for Gemini, GPT-4.1/5, Claude, LLaVA, or Llama-Vision",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = supportsVision, onCheckedChange = null)
                }

                Text(
                    text = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.privacy_ai_provider_outbound_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("provider_outbound_data_disclosure")
                )

                OutlinedButton(
                    onClick = { onTestConnection(draftProfile) },
                    enabled = !uiState.isTestingProvider,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("provider_test_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (uiState.isTestingProvider) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Testing...")
                    } else {
                        Text("Test Connection")
                    }
                }

                uiState.providerTestStatus?.let { status ->
                    val ok = status.startsWith("Connected") || status.startsWith("Found")
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                        color = if (ok) ProteinEmerald else FatRose
                    )
                }

                validationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = FatRose
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val allowLocal = initial.providerType == AiProviderType.OLLAMA ||
                        initial.providerType == AiProviderType.LM_STUDIO ||
                        initial.providerType == AiProviderType.OPENAI_COMPATIBLE
                    val urlCheck = AiUrlValidator.validateEndpoint(draftProfile.baseUrl, allowLocal)
                    val parsedHost = urlCheck.getOrNull()?.let { runCatching { java.net.URI(it).host.orEmpty() }.getOrDefault("") }.orEmpty()
                    val needsKey = initial.providerType.requiresApiKey &&
                        !(initial.providerType == AiProviderType.OPENAI_COMPATIBLE && AiUrlValidator.isLoopbackOrPrivateLan(parsedHost))
                    if (urlCheck.isFailure) {
                        validationError = urlCheck.exceptionOrNull()?.localizedMessage
                    } else if (needsKey && draftProfile.apiKey.isBlank()) {
                        validationError = "Please enter your ${initial.providerType.shortBadge} API key."
                    } else if (draftProfile.modelId.isBlank()) {
                        validationError = "Enter or select a model name."
                    } else {
                        onSave(draftProfile.copy(baseUrl = urlCheck.getOrThrow()))
                    }
                },
                modifier = Modifier.testTag("provider_save_button")
            ) {
                Text("Save Model")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
