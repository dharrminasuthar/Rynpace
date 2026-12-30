package app.rynpace.github.ui.ai

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilledTonalButton

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.BridgeRuntimeState
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.SubscribedAiApp
import app.rynpace.github.data.ai.SubscriptionAiBridge
import app.rynpace.github.ui.components.ObsidianHeroCard
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.RynpaceTheme
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily

@Composable
fun subscribedAppAccent(app: SubscribedAiApp): Color {
    val extendedColors = RynpaceTheme.colors
    return when (app) {
        SubscribedAiApp.CHATGPT -> extendedColors.proteinInk
        SubscribedAiApp.CLAUDE -> extendedColors.carbsInk
        SubscribedAiApp.GEMINI -> extendedColors.hydrationInk
    }
}

/**
 * Manual prompt sharing and reply review, with advanced connector setup kept separate.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubscriptionConnectHeroCard(
    selectedApp: SubscribedAiApp,
    lastStatusMessage: String?,
    onSelectApp: (SubscribedAiApp) -> Unit,
    onAskInSubscribedApp: (SubscribedAiApp, String) -> Unit,
    onOpenImportReplyDialog: () -> Unit,
    onOpenConnectorWizard: (SubscribedAiApp) -> Unit,
    onQuickSetupApiKeyProvider: (AiProviderType) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = subscribedAppAccent(selectedApp)
    var showApiKeyAlternatives by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ObsidianHeroCard(glowAccent = PlasmaMagenta) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "USE YOUR OWN ASSISTANT",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = TelemetryMonoFontFamily,
                        letterSpacing = 1.0.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = PlasmaMagenta
                )
            }

            Text(
                text = "Manual handoff to ${selectedApp.displayName}",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = HeroTextPrimary
            )

            Text(
                text = "1. Review the exact data leaving your device. 2. Open ${selectedApp.displayName} and bring the reply back via Share or Import Reply. 3. Approve or reject every suggested log — nothing saves automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = HeroTextSecondary
            )

            // 3 Subscription App Selector Tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SubscribedAiApp.entries.forEach { app ->
                    val isSelected = app == selectedApp
                    val tileAccent = subscribedAppAccent(app)
                    Surface(
                        onClick = { onSelectApp(app) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) tileAccent.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.06f),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) tileAccent else HeroBorderRim
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sub_app_tile_${app.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isSelected) tileAccent else HeroTextSecondary.copy(alpha = 0.4f))
                            )
                            Text(
                                text = app.displayName,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = HeroTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.planBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) tileAccent else HeroTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Coaching prompt choices
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Choose a prompt to review for ${selectedApp.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = HeroTextSecondary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(SubscriptionAiBridge.quickTemplates, key = { it.id }) { template ->
                        Surface(
                            onClick = { onAskInSubscribedApp(selectedApp, template.prompt) },
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, HeroBorderRim),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("sub_quick_prompt_${template.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = template.shortLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = HeroTextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Primary Actions: Launch App & Import Reply
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onAskInSubscribedApp(selectedApp, "") },
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp)
                        .testTag("ask_in_subscribed_app_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Review prompt",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onOpenImportReplyDialog,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("import_subscribed_reply_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Import Reply",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = HeroTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Live Connector Wizard CTA (Claude Remote MCP / ChatGPT Custom GPT / Gemini Gem)
            Surface(
                onClick = { onOpenConnectorWizard(selectedApp) },
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_connector_wizard_button")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = selectedApp.connectorTitle,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = HeroTextPrimary
                            )
                            Text(
                                text = "Advanced setup for your own relay",
                                style = MaterialTheme.typography.labelSmall,
                                color = HeroTextSecondary
                            )
                        }
                    }
                    Text(
                        text = "Setup",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = accent
                    )
                }
            }

            if (!lastStatusMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ProteinEmerald.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = ProteinEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = lastStatusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = HeroTextPrimary
                        )
                    }
                }
            }
        }

        // Secondary Collapsible Option: Developer API Keys or Local Ollama
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Optional: Developer API Key or Local Ollama",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "For direct in-app chat, photo macro scan & voice logging",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    TextButton(
                        onClick = { showApiKeyAlternatives = !showApiKeyAlternatives },
                        modifier = Modifier.testTag("toggle_byok_api_options_button")
                    ) {
                        Text(if (showApiKeyAlternatives) "Hide" else "Configure")
                    }
                }

                if (showApiKeyAlternatives) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiProviderType.entries.forEach { type ->
                            FilterChip(
                                selected = false,
                                onClick = { onQuickSetupApiKeyProvider(type) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (type.requiresApiKey) Icons.Default.Key else Icons.Default.Hub,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                label = { Text(type.shortBadge) },
                                modifier = Modifier.testTag("quick_setup_${type.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact strip shown when an API key IS already configured so users can still use
 * their paid ChatGPT / Claude / Gemini subscription whenever they want at $0 cost.
 */
@Composable
fun CompactSubscriptionBar(
    selectedApp: SubscribedAiApp,
    onAskInApp: () -> Unit,
    onImportReply: () -> Unit,
    onOpenWizard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = subscribedAppAccent(selectedApp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = selectedApp.displayName,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = accent,
                modifier = Modifier.padding(end = 6.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(
                onClick = onAskInApp,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("Review", style = MaterialTheme.typography.labelSmall)
            }
            TextButton(
                onClick = onImportReply,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("Import", style = MaterialTheme.typography.labelSmall)
            }
            FilledTonalButton(
                onClick = onOpenWizard,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Connect", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

/**
 * Modal dialog to paste or review Android-shared replies from ChatGPT, Claude, or Gemini
 * with real-time preview of detected CoreMetric actions before queueing to Approval Queue.
 */
@Composable
fun ImportSubscriptionReplyDialog(
    initialDraft: String,
    initialApp: SubscribedAiApp,
    onDismiss: () -> Unit,
    onImport: (rawReply: String, sourceApp: SubscribedAiApp) -> Unit
) {
    val context = LocalContext.current
    var sourceApp by remember(initialApp) { mutableStateOf(initialApp) }
    var rawText by remember(initialDraft) { mutableStateOf(initialDraft) }

    val preview = remember(rawText) {
        SubscriptionAiBridge.parseExternalReply(rawText)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DownloadDone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Import Subscribed AI Reply",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Share directly from ChatGPT, Claude, or Gemini (Share → Rynpace) or paste the reply below. Every detected meal, workout, or split queues safely for your 1-tap approval.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SubscribedAiApp.entries.forEach { app ->
                        FilterChip(
                            selected = sourceApp == app,
                            onClick = { sourceApp = app },
                            label = { Text(app.displayName, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (clip.isNotBlank()) {
                            rawText = clip
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("import_reply_paste_clipboard_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Paste from Clipboard")
                }

                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("Reply from ${sourceApp.displayName}") },
                    placeholder = { Text("Paste coaching reply or <rynpace_propose> blocks...") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_reply_text_input")
                )

                // Live Preview of Detected Actions
                if (rawText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (preview.proposals.isNotEmpty()) {
                            ProteinEmerald.copy(alpha = 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (preview.proposals.isNotEmpty()) ProteinEmerald.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (preview.proposals.isNotEmpty()) {
                                    "Detected ${preview.proposals.size} Action(s) Ready to Queue"
                                } else {
                                    "Coaching Text Only (No Structured Log Blocks Found)"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (preview.proposals.isNotEmpty()) ProteinEmerald
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            preview.proposals.forEach { prop ->
                                Text(
                                    text = "• [${prop.actionType.name}] ${prop.title} — ${prop.summary}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(rawText, sourceApp) },
                enabled = rawText.isNotBlank(),
                modifier = Modifier.testTag("import_reply_confirm_button")
            ) {
                Text(
                    if (preview.proposals.isNotEmpty()) "Queue ${preview.proposals.size} Action(s)"
                    else "Import Reply"
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Step-by-step Guided Subscription Connector Wizard for:
 * - Claude Pro / Max (Remote MCP Connector)
 * - ChatGPT Plus / Pro (Custom GPT OpenAPI Action + MCP)
 * - Google Gemini Advanced (Custom Gem and reviewed handoff)
 */
@Composable
fun SubscriptionConnectorWizardDialog(
    initialApp: SubscribedAiApp,
    bridgeConfig: LocalBridgeConfig,
    bridgeRuntime: BridgeRuntimeState,
    onEnableBridge: () -> Unit,
    onOpenMcpTab: () -> Unit,
    onLaunchAppWithSnapshot: (SubscribedAiApp) -> Unit,
    onCopiedMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedApp by remember(initialApp) { mutableStateOf(initialApp) }
    val accent = subscribedAppAccent(selectedApp)

    val remoteReady = bridgeRuntime.remoteReadyFor(bridgeConfig)
    val publicDomain = bridgeConfig.publicDomain
    val mcpUrl = bridgeConfig.publicMcpUrl
    val restBaseUrl = bridgeConfig.publicRestBaseUrl
    val openApiUrl = "$restBaseUrl/openapi.json"
    val hasToken = bridgeConfig.bearerToken.isNotBlank()
    val maskedTokenDisplay = app.rynpace.github.data.platform.SecureClipboardHelper.maskSecretForDisplay(bridgeConfig.bearerToken)
    val maskedAuthHeaderDisplay = app.rynpace.github.data.platform.SecureClipboardHelper.maskSecretForDisplay(
        bridgeConfig.bearerToken,
        prefix = "Bearer "
    )

    fun copyPublicText(label: String, value: String, message: String = "Copied $label.") {
        app.rynpace.github.data.platform.SecureClipboardHelper.copyPublicSetupText(context, label, value)
        onCopiedMessage(message)
    }

    fun copySensitiveToken(label: String, secretValue: String) {
        if (!hasToken) {
            onCopiedMessage("Generate a Bearer token in the MCP & API tab first.")
            return
        }
        app.rynpace.github.data.platform.SecureClipboardHelper.copySensitiveSecret(context, label, secretValue)
        onCopiedMessage("Copied private $label (marked sensitive on clipboard). Paste only into trusted clients.")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Link, contentDescription = null, tint = accent)
                Text(
                    text = "Subscription Connector Guide",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // App Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SubscribedAiApp.entries.forEach { app ->
                        FilterChip(
                            selected = selectedApp == app,
                            onClick = { selectedApp = app },
                            label = { Text(app.displayName, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("wizard_tab_${app.name.lowercase()}")
                        )
                    }
                }

                // Bridge status banner for Remote MCP / Custom GPT Actions
                if (selectedApp.supportsDirectRemoteConnector) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (bridgeConfig.enabled) ProteinEmerald.copy(alpha = 0.12f) else CarbsAmber.copy(alpha = 0.12f),
                        border = BorderStroke(
                            1.dp,
                            if (bridgeConfig.enabled) ProteinEmerald.copy(alpha = 0.4f) else CarbsAmber.copy(alpha = 0.4f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (remoteReady) "Relay connected" else "Remote connection unavailable",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (bridgeConfig.enabled) ProteinEmerald else CarbsAmber
                                )
                                Text(
                                    text = if (remoteReady) publicDomain else "A cloud connector needs your own secure relay.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!bridgeConfig.enabled && bridgeConfig.hasRelaySettings &&
                                bridgeConfig.exposureMode == app.rynpace.github.data.ai.BridgeExposureMode.CLOUD_DOMAIN) {
                                TextButton(
                                    onClick = onEnableBridge,
                                    modifier = Modifier.testTag("wizard_enable_bridge_button")
                                ) {
                                    Text("Enable Now")
                                }
                            }
                        }
                    }
                }

                if (selectedApp.supportsDirectRemoteConnector && !remoteReady) {
                    Text("Configure a self-hosted relay in MCP & API or use Share with AI. Your subscription does not automatically include API access.")
                } else when (selectedApp) {
                    SubscribedAiApp.CLAUDE -> {
                        Text(
                            text = "If your Claude account supports custom MCP and bearer authentication",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        WizardStepItem(
                            step = "1",
                            text = "Open Claude (Web, Desktop, or Mobile) → Settings → Connectors → Add Custom Connector."
                        )
                        WizardStepItem(
                            step = "2",
                            text = "Paste your Rynpace Remote MCP URL below and set Authorization header to Bearer <your token>."
                        )
                        WizardStepItem(
                            step = "3",
                            text = "Ask Claude \"Check my Rynpace protein & recovery\"—Claude calls your phone directly and queues writes for your tap approval."
                        )

                        CopyableCredentialRow(
                            label = "Remote MCP URL (Public)",
                            value = mcpUrl,
                            onCopy = { copyPublicText("Claude MCP URL", mcpUrl) }
                        )
                        CopyableCredentialRow(
                            label = "Authorization Header (Private Secret)",
                            value = maskedAuthHeaderDisplay,
                            isSensitive = true,
                            copyButtonTestTag = "wizard_copy_claude_auth_sensitive",
                            onCopy = {
                                copySensitiveToken(
                                    label = "Authorization Header",
                                    secretValue = "Bearer ${bridgeConfig.bearerToken}"
                                )
                            }
                        )
                        OutlinedButton(
                            onClick = {
                                val snippet = LocalMcpRestBridgeServer.buildMcpClientConfigSnippet(
                                    endpointUrl = mcpUrl,
                                    bearerToken = bridgeConfig.bearerToken,
                                    serverKey = "rynpace-${bridgeConfig.normalizedHandle.ifBlank { "me" }}",
                                    includeSecretToken = false
                                )
                                copyPublicText(
                                    label = "Claude MCP Redacted JSON Config",
                                    value = snippet,
                                    message = "Copied redacted Claude MCP JSON. Paste your private token into the placeholder."
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("wizard_copy_claude_json"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Redacted Claude MCP JSON")
                        }
                    }

                    SubscribedAiApp.CHATGPT -> {
                        Text(
                            text = "If your ChatGPT account supports custom actions and bearer authentication",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        WizardStepItem(
                            step = "1",
                            text = "Open ChatGPT → Explore GPTs → Create → Configure → paste the Rynpace Coach Instructions below."
                        )
                        WizardStepItem(
                            step = "2",
                            text = "Under Actions, tap Create New Action → Import from URL → paste your OpenAPI Schema URL."
                        )
                        WizardStepItem(
                            step = "3",
                            text = "Set Authentication to API Key → Auth Type: Bearer → paste your Rynpace Bearer Token."
                        )

                        CopyableCredentialRow(
                            label = "OpenAPI Schema URL (Public)",
                            value = openApiUrl,
                            onCopy = { copyPublicText("OpenAPI Schema URL", openApiUrl) }
                        )
                        CopyableCredentialRow(
                            label = "Bearer Token (Private Secret)",
                            value = maskedTokenDisplay,
                            isSensitive = true,
                            copyButtonTestTag = "wizard_copy_chatgpt_token_sensitive",
                            onCopy = {
                                copySensitiveToken(
                                    label = "Bearer Token",
                                    secretValue = bridgeConfig.bearerToken
                                )
                            }
                        )
                        OutlinedButton(
                            onClick = {
                                copyPublicText(
                                    "ChatGPT Custom GPT Instructions",
                                    SubscriptionAiBridge.buildChatGptCustomGptInstructions(publicDomain)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("wizard_copy_chatgpt_instructions"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Custom GPT Coach Instructions")
                        }
                    }

                    SubscribedAiApp.GEMINI -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = HydrationSky.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, HydrationSky.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = HydrationSky,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Review a prompt for Gemini, then import the reply to review any suggested changes.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        WizardStepItem(
                            step = "1",
                            text = "Open Gemini → Gem Manager → New Gem → name it \"Rynpace Coach\" and paste the Gem Blueprint below."
                        )
                        WizardStepItem(
                            step = "2",
                            text = "Choose Gemini in AI Coach, then tap Review prompt. Check the included data before sharing."
                        )
                        WizardStepItem(
                            step = "3",
                            text = "Share the reply to Rynpace or paste it in Import Reply. Review each suggestion before saving."
                        )

                        OutlinedButton(
                            onClick = {
                                copyPublicText(
                                    "Gemini Coach Gem Instructions",
                                    SubscriptionAiBridge.buildGeminiGemInstructions()
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("wizard_copy_gemini_blueprint"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Gemini Gem Blueprint")
                        }

                        Button(
                            onClick = { onLaunchAppWithSnapshot(SubscribedAiApp.GEMINI) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("wizard_launch_gemini_now"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Gemini with Live Snapshot")
                        }
                    }
                }

                if (selectedApp.supportsDirectRemoteConnector) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenMcpTab()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Set up your own relay")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}

@Composable
private fun WizardStepItem(step: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        ) {
            Box(
                modifier = Modifier.size(22.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = step,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = TelemetryMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CopyableCredentialRow(
    label: String,
    value: String,
    isSensitive: Boolean = false,
    copyButtonTestTag: String? = null,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isSensitive) {
            CarbsAmber.copy(alpha = 0.08f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        border = BorderStroke(
            1.dp,
            if (isSensitive) CarbsAmber.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (isSensitive) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (isSensitive) CarbsAmber else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = TelemetryMonoFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isSensitive) {
                    Text(
                        text = "Marked sensitive in Android clipboard previews.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onCopy,
                modifier = if (copyButtonTestTag != null) Modifier.testTag(copyButtonTestTag) else Modifier
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy $label",
                    tint = if (isSensitive) CarbsAmber else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
