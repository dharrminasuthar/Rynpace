package app.rynpace.github.ui.ai

import app.rynpace.github.ui.confirmRemoval
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.data.ai.AgentAuditEntry
import app.rynpace.github.data.ai.AiUrlValidator
import app.rynpace.github.data.ai.BridgeDiagnosticReport
import app.rynpace.github.data.ai.BridgeExposureMode
import app.rynpace.github.data.ai.BridgeHandlerCheckState
import app.rynpace.github.data.ai.BridgeListenerState
import app.rynpace.github.data.ai.BridgeOverallReadiness
import app.rynpace.github.data.ai.BridgeRuntimeState
import app.rynpace.github.data.ai.CoreMetricCloudTunnelClient
import app.rynpace.github.data.ai.DomainHandleValidator
import app.rynpace.github.data.ai.ExternalMcpServerConfig
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.PendingAgentWrite
import app.rynpace.github.data.ai.TunnelConnectionStatus
import app.rynpace.github.ui.components.ObsidianHeroCard
import app.rynpace.github.ui.theme.CarbsAmber
import app.rynpace.github.ui.theme.FatRose
import app.rynpace.github.ui.theme.HeroBorderRim
import app.rynpace.github.ui.theme.HeroTextPrimary
import app.rynpace.github.ui.theme.HeroTextSecondary
import app.rynpace.github.ui.theme.HydrationSky
import app.rynpace.github.ui.theme.OnPlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaMagenta
import app.rynpace.github.ui.theme.PlasmaMagentaFill
import app.rynpace.github.ui.theme.ProteinEmerald
import app.rynpace.github.ui.theme.TelemetryMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun McpAgentBridgeTab(
    bridgeConfig: LocalBridgeConfig,
    bridgeRuntime: BridgeRuntimeState,
    externalServers: List<ExternalMcpServerConfig>,
    pendingWrites: List<PendingAgentWrite>,
    auditLog: List<AgentAuditEntry>,
    isDiscoveringMcp: Boolean,
    mcpDiscoveryStatus: String?,
    isRunningSelfTest: Boolean = false,
    selfTestStatus: String? = null,
    diagnosticReport: BridgeDiagnosticReport? = null,
    onUpdateBridge: ((LocalBridgeConfig) -> LocalBridgeConfig) -> Unit,
    onSelectExposureMode: (BridgeExposureMode) -> Unit,
    onSaveDomainSettings: (
        handle: String,
        baseDomain: String,
        relayUrl: String,
        relaySecret: String,
        enforceHostHeader: Boolean,
        onDone: (Result<String>) -> Unit
    ) -> Unit,
    onReconnectTunnel: () -> Unit,
    onRunSelfTest: () -> Unit,
    onRotateToken: () -> Unit,
    onApproveWrite: (String) -> Unit,
    onRejectWrite: (String) -> Unit,
    onSaveExternalMcp: (ExternalMcpServerConfig) -> Unit,
    onToggleExternalMcp: (ExternalMcpServerConfig, Boolean) -> Unit,
    onDeleteExternalMcp: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val contextLabels = androidx.compose.ui.platform.LocalResources.current
    val clipboard = LocalClipboardManager.current
    var showAddMcpDialog by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<ExternalMcpServerConfig?>(null) }
    var applyingRelay by remember { mutableStateOf(false) }
    var showEdgeWorkerDialog by remember { mutableStateOf(false) }
    var showAdvancedRelay by rememberSaveable { mutableStateOf(false) }

    var draftHandle by rememberSaveable { mutableStateOf(bridgeConfig.normalizedHandle) }
    var draftBaseDomain by rememberSaveable { mutableStateOf(bridgeConfig.normalizedBaseDomain) }
    var draftRelayUrl by rememberSaveable { mutableStateOf(bridgeConfig.relayGatewayUrl) }
    var draftRelaySecret by rememberSaveable { mutableStateOf(bridgeConfig.relayRegistrationSecret) }
    var draftEnforceHost by rememberSaveable { mutableStateOf(bridgeConfig.enforceHostHeader) }
    var domainValidationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(
        bridgeConfig.normalizedHandle,
        bridgeConfig.normalizedBaseDomain,
        bridgeConfig.relayGatewayUrl,
        bridgeConfig.relayRegistrationSecret
    ) {
        if (draftHandle.isBlank()) draftHandle = bridgeConfig.normalizedHandle
        if (draftBaseDomain.isBlank()) draftBaseDomain = bridgeConfig.normalizedBaseDomain
        if (draftRelayUrl.isBlank()) draftRelayUrl = bridgeConfig.relayGatewayUrl
        if (draftRelaySecret.isBlank()) draftRelaySecret = bridgeConfig.relayRegistrationSecret
    }

    val pendingRelayEdits = draftHandle != bridgeConfig.normalizedHandle ||
        draftBaseDomain != bridgeConfig.normalizedBaseDomain ||
        draftRelayUrl != bridgeConfig.relayGatewayUrl ||
        draftRelaySecret != bridgeConfig.relayRegistrationSecret ||
        draftEnforceHost != bridgeConfig.enforceHostHeader

    val previewHandle = DomainHandleValidator.sanitizeHandle(draftHandle).ifBlank { "yourname" }
    val previewBase = DomainHandleValidator.normalizeBaseDomain(draftBaseDomain)
    val previewFullDomain = if (previewBase.isBlank()) "your own domain" else "$previewHandle.$previewBase"
    val remoteReady = bridgeRuntime.remoteReadyFor(bridgeConfig) && !pendingRelayEdits

    val activeMcpUrl = if (remoteReady) {
        bridgeConfig.publicMcpUrl
    } else {
        bridgeRuntime.localMcpEndpointUrl
    }
    val activeRestUrl = if (remoteReady) {
        bridgeConfig.publicRestBaseUrl
    } else {
        bridgeRuntime.localRestBaseUrl
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Personal On-Device Dynamic Domain & MCP/REST Server Hero Card
        item {
            val handlerState = diagnosticReport?.handlerCheckState ?: BridgeHandlerCheckState.NOT_RUN
            val overallReadiness = bridgeRuntime.overallReadiness(handlerState)
            val heroGlow = when {
                bridgeRuntime.listenerState == BridgeListenerState.BIND_FAILED -> FatRose
                overallReadiness == BridgeOverallReadiness.READY_REMOTE -> ProteinEmerald
                overallReadiness == BridgeOverallReadiness.READY_LOCAL -> PlasmaMagenta
                else -> HydrationSky
            }
            val heroHeadline = when (bridgeRuntime.listenerState) {
                BridgeListenerState.RUNNING -> "Phone Bridge Listening"
                BridgeListenerState.STARTING -> "Phone Bridge Starting..."
                BridgeListenerState.BIND_FAILED -> "Phone Bridge Bind Failed"
                BridgeListenerState.STOPPED -> "Phone Bridge Stopped"
            }
            ObsidianHeroCard(glowAccent = heroGlow) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = bridgeConfig.enabled,
                            role = Role.Switch,
                            onValueChange = { enabled ->
                                if (enabled && bridgeConfig.exposureMode == BridgeExposureMode.CLOUD_DOMAIN &&
                                    (!bridgeConfig.hasRelaySettings || pendingRelayEdits)) {
                                    onShowMessage("Save your own domain and relay first.")
                                } else onUpdateBridge { it.copy(enabled = enabled) }
                            }
                        )
                        .testTag("toggle_local_mcp_bridge"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "PERSONAL ON-DEVICE MCP & API",
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = when (bridgeRuntime.listenerState) {
                                BridgeListenerState.RUNNING -> PlasmaMagenta
                                BridgeListenerState.BIND_FAILED -> FatRose
                                else -> HydrationSky
                            }
                        )
                        Text(
                            text = heroHeadline,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = HeroTextPrimary,
                            modifier = Modifier.testTag("bridge_listener_status_title")
                        )
                    }
                    Switch(
                        checked = bridgeConfig.enabled,
                        onCheckedChange = null
                    )
                }

                // Independent Listener, Relay, and Internal Handler Check Status Strip (#123)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val listenerColor = when (bridgeRuntime.listenerState) {
                        BridgeListenerState.RUNNING -> ProteinEmerald
                        BridgeListenerState.STARTING -> CarbsAmber
                        BridgeListenerState.BIND_FAILED -> FatRose
                        BridgeListenerState.STOPPED -> HeroTextSecondary
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = listenerColor.copy(alpha = 0.16f),
                        modifier = Modifier.testTag("bridge_listener_status_badge")
                    ) {
                        Text(
                            text = bridgeRuntime.listenerState.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = listenerColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    val handlerColor = when (handlerState) {
                        BridgeHandlerCheckState.PASSED -> if (bridgeRuntime.listenerState == BridgeListenerState.RUNNING) ProteinEmerald else CarbsAmber
                        BridgeHandlerCheckState.FAILED -> FatRose
                        BridgeHandlerCheckState.NOT_RUN -> HeroTextSecondary
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = handlerColor.copy(alpha = 0.16f),
                        modifier = Modifier.testTag("bridge_handler_check_badge")
                    ) {
                        Text(
                            text = handlerState.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = handlerColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // Zero Cloud Database Privacy Guarantee Pill
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ProteinEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    var showFullMcpNote by rememberSaveable { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = ProteinEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.privacy_mcp_bridge_disclosure),
                                style = MaterialTheme.typography.labelSmall,
                                color = HeroTextPrimary,
                                maxLines = if (showFullMcpNote) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("mcp_bridge_privacy_disclosure")
                            )
                            Text(
                                text = if (showFullMcpNote) "Show less" else "Read full bridge note",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = ProteinEmerald,
                                modifier = Modifier
                                    .clickable { showFullMcpNote = !showFullMcpNote }
                                    .padding(vertical = 4.dp)
                            )
                        }
                    }
                }

                // Direct HTTP is restricted to the phone.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(BridgeExposureMode.LOOPBACK, BridgeExposureMode.CLOUD_DOMAIN).forEach { mode ->
                        val selected = bridgeConfig.exposureMode == mode
                        val icon = when (mode) {
                            BridgeExposureMode.CLOUD_DOMAIN -> Icons.Default.Public
                            BridgeExposureMode.WIFI_LAN -> Icons.Default.Lan
                            BridgeExposureMode.LOOPBACK -> Icons.Default.PhoneAndroid
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = selected,
                                    onClick = { onSelectExposureMode(mode) },
                                    role = Role.Tab
                                )
                                .semantics(mergeDescendants = true) {
                                    contentDescription = mode.label
                                }
                                .testTag("bridge_mode_${mode.name.lowercase()}"),
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) PlasmaMagentaFill else Color.White.copy(alpha = 0.06f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) PlasmaMagenta else HeroBorderRim
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (selected) OnPlasmaMagenta else HeroTextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = when (mode) {
                                        BridgeExposureMode.CLOUD_DOMAIN -> "Domain"
                                        BridgeExposureMode.WIFI_LAN -> "Wi-Fi"
                                        BridgeExposureMode.LOOPBACK -> "Local"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) OnPlasmaMagenta else HeroTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clearAndSetSemantics {}
                                )
                            }
                        }
                    }
                }

                Text(
                    text = bridgeConfig.exposureMode.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = HeroTextSecondary
                )

                // Dynamic Per-User Subdomain Configurator (shown in Internet Domain mode)
                AnimatedVisibility(visible = bridgeConfig.exposureMode == BridgeExposureMode.CLOUD_DOMAIN) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = 0.05f),
                        border = BorderStroke(1.dp, HeroBorderRim)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "SELF-HOSTED RELAY",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        letterSpacing = 1.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = HydrationSky
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = when (bridgeRuntime.tunnelStatus) {
                                        TunnelConnectionStatus.CONNECTED -> ProteinEmerald.copy(alpha = 0.18f)
                                        TunnelConnectionStatus.SUBDOMAIN_TAKEN,
                                        TunnelConnectionStatus.ERROR -> FatRose.copy(alpha = 0.18f)
                                        TunnelConnectionStatus.CONNECTING,
                                        TunnelConnectionStatus.RECONNECTING -> CarbsAmber.copy(alpha = 0.18f)
                                        else -> Color.White.copy(alpha = 0.08f)
                                    }
                                ) {
                                    Text(
                                        text = bridgeRuntime.tunnelLatencyMs?.let {
                                            "${bridgeRuntime.tunnelStatus.label} • ${it}ms"
                                        } ?: bridgeRuntime.tunnelStatus.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = when (bridgeRuntime.tunnelStatus) {
                                            TunnelConnectionStatus.CONNECTED -> ProteinEmerald
                                            TunnelConnectionStatus.SUBDOMAIN_TAKEN,
                                            TunnelConnectionStatus.ERROR -> FatRose
                                            TunnelConnectionStatus.CONNECTING,
                                            TunnelConnectionStatus.RECONNECTING -> CarbsAmber
                                            else -> HeroTextSecondary
                                        },
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            // Live Domain Preview
                            Text(
                                text = if (remoteReady) "Connected · https://$previewFullDomain" else "Preview only · $previewFullDomain",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = TelemetryMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = PlasmaMagenta,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("dynamic_domain_preview")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = draftHandle,
                                    onValueChange = {
                                        draftHandle = it.lowercase().filter { ch -> ch.isLetterOrDigit() || ch == '-' }
                                        domainValidationError = null
                                    },
                                    label = { Text("Username Handle (e.g. frank)") },
                                    suffix = {
                                        if (previewBase.isNotBlank()) {
                                            Text(
                                                text = ".$previewBase",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                                                color = HeroTextSecondary
                                            )
                                        }
                                    },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = HeroTextPrimary,
                                        unfocusedTextColor = HeroTextPrimary,
                                        focusedBorderColor = PlasmaMagenta,
                                        unfocusedBorderColor = HeroBorderRim,
                                        focusedLabelColor = PlasmaMagenta,
                                        unfocusedLabelColor = HeroTextSecondary
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("domain_handle_input")
                                )
                                Button(
                                    onClick = {
                                        onSaveDomainSettings(
                                            draftHandle,
                                            draftBaseDomain,
                                            draftRelayUrl,
                                            draftRelaySecret,
                                            draftEnforceHost
                                        ) { res ->
                                            res.fold(
                                                onSuccess = { _ ->
                                                    domainValidationError = null
                                                    draftHandle = DomainHandleValidator.sanitizeHandle(draftHandle)
                                                    onShowMessage("Relay settings saved. Enable the bridge to connect.")
                                                },
                                                onFailure = { err ->
                                                    domainValidationError = err.localizedMessage
                                                }
                                            )
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = PlasmaMagentaFill,
                                        contentColor = OnPlasmaMagenta
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(54.dp)
                                        .testTag("save_domain_handle_button")
                                ) {
                                    Text("Apply", fontWeight = FontWeight.Bold)
                                }
                            }

                            domainValidationError?.let { err ->
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FatRose
                                )
                            }

                            // Tunnel status detail + collision suggestion / Retry
                            Text(
                                text = bridgeRuntime.tunnelStatusDetail,
                                style = MaterialTheme.typography.labelSmall,
                                color = HeroTextSecondary
                            )

                            bridgeRuntime.suggestedAlternateHandle?.let { suggestion ->
                                OutlinedButton(
                                    onClick = {
                                        draftHandle = suggestion
                                        onSaveDomainSettings(
                                            suggestion,
                                            draftBaseDomain,
                                            draftRelayUrl,
                                            draftRelaySecret,
                                            draftEnforceHost
                                        ) { res ->
                                            res.onSuccess { onShowMessage("Handle saved. Enable the bridge to connect.") }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, CarbsAmber)
                                ) {
                                    val domainSuffix = if (previewBase.isNotBlank()) ".$previewBase" else ""
                                    Text("Use Available Handle: $suggestion$domainSuffix", color = CarbsAmber)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showAdvancedRelay = !showAdvancedRelay },
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("toggle_advanced_relay"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, HeroBorderRim)
                                ) {
                                    Icon(
                                        imageVector = if (showAdvancedRelay) Icons.Default.ExpandLess else Icons.Default.Tune,
                                        contentDescription = null,
                                        tint = HeroTextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (pendingRelayEdits) "Relay · Unsaved" else "Relay Config", color = HeroTextPrimary, maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = onReconnectTunnel,
                                    enabled = bridgeConfig.enabled,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("reconnect_tunnel_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, HydrationSky.copy(alpha = 0.6f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = HydrationSky,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Retry Tunnel", color = HydrationSky, maxLines = 1)
                                }
                            }

                            // Collapsible Advanced Relay Gateway + Custom Base Domain + Edge Router Script
                            if (showAdvancedRelay) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = draftBaseDomain,
                                        onValueChange = {
                                            draftBaseDomain = it
                                            domainValidationError = null
                                        },
                                        label = { Text("Your wildcard domain (required)") },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = HeroTextPrimary,
                                            unfocusedTextColor = HeroTextPrimary,
                                            focusedBorderColor = HydrationSky,
                                            unfocusedBorderColor = HeroBorderRim,
                                            focusedLabelColor = HydrationSky,
                                            unfocusedLabelColor = HeroTextSecondary
                                        ),
                                        modifier = Modifier.fillMaxWidth().testTag("base_domain_input")
                                    )
                                    OutlinedTextField(
                                        value = draftRelayUrl,
                                        onValueChange = {
                                            draftRelayUrl = it
                                            domainValidationError = null
                                        },
                                        label = { Text("Stateless WSS Relay URL") },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = HeroTextPrimary,
                                            unfocusedTextColor = HeroTextPrimary,
                                            focusedBorderColor = HydrationSky,
                                            unfocusedBorderColor = HeroBorderRim,
                                            focusedLabelColor = HydrationSky,
                                            unfocusedLabelColor = HeroTextSecondary
                                        ),
                                        modifier = Modifier.fillMaxWidth().testTag("relay_gateway_url_input")
                                    )
                                    OutlinedTextField(
                                        value = draftRelaySecret,
                                        onValueChange = {
                                            draftRelaySecret = it
                                            domainValidationError = null
                                        },
                                        label = { Text("Relay Device Secret (X-Relay-Device-Secret)") },
                                        placeholder = { Text("Matches RELAY_DEVICE_SECRET in Worker") },
                                        singleLine = true,
                                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = HeroTextPrimary,
                                            unfocusedTextColor = HeroTextPrimary,
                                            focusedBorderColor = HydrationSky,
                                            unfocusedBorderColor = HeroBorderRim,
                                            focusedLabelColor = HydrationSky,
                                            unfocusedLabelColor = HeroTextSecondary
                                        ),
                                        modifier = Modifier.fillMaxWidth().testTag("relay_secret_input")
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .toggleable(
                                                value = draftEnforceHost,
                                                role = Role.Switch,
                                                onValueChange = { draftEnforceHost = it }
                                            )
                                            .testTag("toggle_strict_host_header"),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Strict Host Header Check",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = HeroTextPrimary
                                            )
                                            Text(
                                                text = "Reject proxied requests whose Host does not match $previewFullDomain",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = HeroTextSecondary
                                            )
                                        }
                                        Switch(
                                            checked = draftEnforceHost,
                                            onCheckedChange = null
                                        )
                                    }
                                    Text(
                                        (if (pendingRelayEdits) "Unsaved changes. " else "Using saved settings. ") +
                                            "Local bridge port ${bridgeConfig.port} is fixed here.",
                                        color = HeroTextPrimary, modifier = Modifier.testTag("relay_status"))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            enabled = pendingRelayEdits && !applyingRelay,
                                            modifier = Modifier.testTag("relay_apply"),
                                            onClick = {
                                                applyingRelay = true
                                                onSaveDomainSettings(draftHandle, draftBaseDomain, draftRelayUrl, draftRelaySecret, draftEnforceHost) { result ->
                                                    applyingRelay = false
                                                    domainValidationError = result.exceptionOrNull()?.localizedMessage
                                                    if (result.isSuccess) {
                                                        draftHandle = DomainHandleValidator.sanitizeHandle(draftHandle)
                                                        draftBaseDomain = DomainHandleValidator.normalizeBaseDomain(draftBaseDomain)
                                                        draftRelayUrl = draftRelayUrl.trim()
                                                        draftRelaySecret = draftRelaySecret.trim()
                                                        onShowMessage("Relay settings saved. Enable the bridge to connect.")
                                                    }
                                                }
                                            }
                                        ) { Text("Apply") }
                                        OutlinedButton(
                                            enabled = pendingRelayEdits && !applyingRelay,
                                            modifier = Modifier.testTag("relay_cancel"),
                                            onClick = {
                                                draftHandle = bridgeConfig.normalizedHandle
                                                draftBaseDomain = bridgeConfig.normalizedBaseDomain
                                                draftRelayUrl = bridgeConfig.relayGatewayUrl
                                                draftRelaySecret = bridgeConfig.relayRegistrationSecret
                                                draftEnforceHost = bridgeConfig.enforceHostHeader
                                                domainValidationError = null
                                            }
                                        ) { Text("Cancel") }
                                    }
                                    OutlinedButton(
                                        onClick = { showEdgeWorkerDialog = true },
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("open_edge_worker_guide"),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, PlasmaMagenta.copy(alpha = 0.55f))
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Code,
                                            contentDescription = null,
                                            tint = PlasmaMagenta,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        val edgeLabel = if (previewBase.isNotBlank()) {
                                            "Self-Host Zero-DB Edge Router (*.$previewBase)"
                                        } else {
                                            "Self-Host Zero-DB Edge Router"
                                        }
                                        Text(edgeLabel, color = HeroTextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }

                if (!remoteReady) {
                    Text("Same-device addresses only. A hosted address requires your own connected relay.",
                        style = MaterialTheme.typography.bodySmall)
                }
                // Dynamic Endpoints & Bearer Token Readout
                EndpointCopyRow(
                    label = "MCP Endpoint (Streamable HTTP)",
                    value = activeMcpUrl,
                    onCopy = {
                        app.rynpace.github.data.platform.SecureClipboardHelper.copyPublicSetupText(
                            context = context,
                            label = "Rynpace MCP Endpoint",
                            text = activeMcpUrl
                        )
                        onShowMessage("Copied MCP endpoint URL.")
                    }
                )
                EndpointCopyRow(
                    label = "REST API Base",
                    value = activeRestUrl,
                    onCopy = {
                        app.rynpace.github.data.platform.SecureClipboardHelper.copyPublicSetupText(
                            context = context,
                            label = "Rynpace REST API Base",
                            text = activeRestUrl
                        )
                        onShowMessage("Copied REST API base URL.")
                    }
                )
                EndpointCopyRow(
                    label = "REST OpenAPI 3.0 Spec",
                    value = "$activeRestUrl/openapi.json",
                    onCopy = {
                        app.rynpace.github.data.platform.SecureClipboardHelper.copyPublicSetupText(
                            context = context,
                            label = "Rynpace OpenAPI URL",
                            text = "$activeRestUrl/openapi.json"
                        )
                        onShowMessage("Copied REST OpenAPI URL.")
                    }
                )

                val maskedToken = app.rynpace.github.data.platform.SecureClipboardHelper.maskSecretForDisplay(
                    bridgeConfig.bearerToken
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Private Bearer Token (keep secret)",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = CarbsAmber
                        )
                        Text(
                            text = maskedToken,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFontFamily),
                            color = HeroTextPrimary,
                            modifier = Modifier.testTag("bridge_masked_bearer_token")
                        )
                        Text(
                            text = "Hidden in Android clipboard previews when copied. Rotate anytime if exposed.",
                            style = MaterialTheme.typography.labelSmall,
                            color = HeroTextSecondary
                        )
                    }
                    IconButton(
                        onClick = {
                            val copied = app.rynpace.github.data.platform.SecureClipboardHelper.copySensitiveSecret(
                                context = context,
                                label = "Rynpace Private Bearer Token",
                                secret = bridgeConfig.bearerToken
                            )
                            onShowMessage(
                                if (copied) "Copied private token (marked sensitive). Paste only into trusted clients."
                                else "Bearer token is not ready yet."
                            )
                        },
                        modifier = Modifier.testTag("copy_bearer_token_sensitive_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy Private Bearer Token", tint = CarbsAmber)
                    }
                    IconButton(onClick = onRotateToken) {
                        Icon(Icons.Default.Refresh, contentDescription = "Rotate Bearer Token", tint = HydrationSky)
                    }
                }

                // Primary Copy MCP Config CTA (redacted by default)
                Button(
                    onClick = {
                        val serverKey = if (bridgeConfig.normalizedHandle.isNotBlank()) {
                            "rynpace-${bridgeConfig.normalizedHandle}"
                        } else "rynpace"
                        val snippet = LocalMcpRestBridgeServer.buildMcpClientConfigSnippet(
                            endpointUrl = activeMcpUrl,
                            bearerToken = bridgeConfig.bearerToken,
                            serverKey = serverKey,
                            includeSecretToken = false
                        )
                        app.rynpace.github.data.platform.SecureClipboardHelper.copyPublicSetupText(
                            context = context,
                            label = "Rynpace Redacted MCP JSON",
                            text = snippet
                        )
                        onShowMessage("Copied redacted MCP JSON config. Paste your private token separately.")
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PlasmaMagentaFill,
                        contentColor = OnPlasmaMagenta
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("copy_mcp_config_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Copy Redacted MCP Config JSON", fontWeight = FontWeight.Bold)
                }

                // Secondary quick actions: Copy cURL (redacted) + Self-Test On-Device Dispatcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val curl = LocalMcpRestBridgeServer.buildCurlQuickStartSnippet(
                                restBaseUrl = activeRestUrl,
                                bearerToken = bridgeConfig.bearerToken,
                                includeSecretToken = false
                            )
                            app.rynpace.github.data.platform.SecureClipboardHelper.copyPublicSetupText(
                                context = context,
                                label = "Rynpace Redacted cURL",
                                text = curl
                            )
                            onShowMessage(contextLabels.getString(app.rynpace.github.R.string.curl_template_copied))
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("copy_curl_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HeroBorderRim)
                    ) {
                        Icon(Icons.Default.Terminal, contentDescription = null, tint = HydrationSky, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy cURL (Redacted)", color = HeroTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onRunSelfTest,
                        enabled = !isRunningSelfTest,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("run_bridge_selftest_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ProteinEmerald.copy(alpha = 0.6f))
                    ) {
                        if (isRunningSelfTest) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = ProteinEmerald)
                        } else {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ProteinEmerald, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Check Handlers", color = ProteinEmerald)
                    }
                }

                selfTestStatus?.let { status ->
                    val statusColor = when (diagnosticReport?.overallReadiness) {
                        BridgeOverallReadiness.READY_REMOTE,
                        BridgeOverallReadiness.READY_LOCAL -> ProteinEmerald
                        BridgeOverallReadiness.HANDLERS_ONLY_NOT_SERVING,
                        BridgeOverallReadiness.STARTING -> CarbsAmber
                        BridgeOverallReadiness.NOT_READY -> FatRose
                        null -> if (status.startsWith("Ready")) ProteinEmerald else CarbsAmber
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = statusColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bridge_readiness_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = status,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = TelemetryMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = statusColor
                            )
                            diagnosticReport?.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HeroTextSecondary
                                )
                            }
                        }
                    }
                }

                bridgeRuntime.lastError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = FatRose,
                        modifier = Modifier.testTag("bridge_bind_error_text")
                    )
                }
            }
        }

        // 2. Pending Write Approvals Inbox
        item {
            Text(
                text = "WRITE APPROVAL QUEUE (${pendingWrites.size})",
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = if (pendingWrites.isNotEmpty()) PlasmaMagenta else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (pendingWrites.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = ProteinEmerald)
                        Text(
                            text = "No pending agent writes. Authorized clients can read logs with your Bearer token, while any write (food, water, workouts, weight) waits right here on your phone for explicit tap approval.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(pendingWrites, key = { it.id }) { item ->
                PendingWriteApprovalCard(
                    item = item,
                    onApprove = { onApproveWrite(item.id) },
                    onReject = { onRejectWrite(item.id) }
                )
            }
        }

        // 3. External MCP Tool Servers (MCP Client inside CoreMetric)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "EXTERNAL MCP TOOL SERVERS (${externalServers.size})",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
                FilledTonalButton(
                    onClick = { showAddMcpDialog = true },
                    modifier = Modifier.height(48.dp).testTag("add_external_mcp_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add MCP Server")
                }
            }
        }

        if (isDiscoveringMcp) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Discovering MCP tools...", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        mcpDiscoveryStatus?.let { status ->
            item {
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (externalServers.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Connect External MCP Tools",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Add any Streamable HTTP MCP server (recipes, calendar, weather, custom scripts) so Rynpace's AI Coach can discover and call its tools during chat.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(externalServers, key = { it.id }) { server ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .toggleable(
                                        value = server.enabled,
                                        role = Role.Switch,
                                        onValueChange = { onToggleExternalMcp(server, it) }
                                    )
                                    .testTag("toggle_external_mcp_${server.id}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = server.name,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = server.endpointUrl,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(
                                    checked = server.enabled,
                                    onCheckedChange = null
                                )
                            }
                            IconButton(onClick = confirmRemoval(server.id, "MCP server ${server.name}", "This removes the local token and tools. Revoke remote access with the server operator.") { onDeleteExternalMcp(server.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove ${server.name}", tint = FatRose)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(onClick = { editingServer = server; showAddMcpDialog = true },
                                enabled = !isDiscoveringMcp, modifier = Modifier.testTag("edit_mcp_${server.id}")) {
                                Text("Edit")
                            }
                            TextButton(onClick = { onSaveExternalMcp(server) }, enabled = !isDiscoveringMcp,
                                modifier = Modifier.testTag("refresh_mcp_${server.id}")) {
                                Text("Refresh tools")
                            }
                        }
                        if (server.cachedTools.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(server.cachedTools) { tool ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = HydrationSky.copy(alpha = 0.12f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.Extension, contentDescription = null, tint = HydrationSky, modifier = Modifier.size(13.dp))
                                            Text(
                                                text = tool.name,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                                                color = HydrationSky
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Live Agent Audit Log
        if (auditLog.isNotEmpty()) {
            item {
                Text(
                    text = "RECENT AGENT ACTIVITY",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(auditLog.take(15), key = { it.id }) { entry ->
                val timeStr = remember(entry.timestampMs) {
                    app.rynpace.github.data.CoreMetricDomain.formatTimeHms(entry.timestampMs)
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "[${entry.protocol}] ${entry.action}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = entry.outcome,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = timeStr,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = TelemetryMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showAddMcpDialog) {
        AddExternalMcpServerDialog(
            existing = editingServer,
            onDismiss = { showAddMcpDialog = false; editingServer = null },
            onSave = { server ->
                editingServer = null
                showAddMcpDialog = false
                onSaveExternalMcp(server)
            }
        )
    }

    if (showEdgeWorkerDialog) {
        val workerCode = remember(previewBase) {
            CoreMetricCloudTunnelClient.buildStatelessEdgeWorkerReferenceScript(previewBase)
        }
        AlertDialog(
            onDismissRequest = { showEdgeWorkerDialog = false },
            title = { Text("Zero-DB Stateless Edge Router") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Deploy this stateless Cloudflare Worker on *.$previewBase to route https://<username>.$previewBase/mcp directly to each user's phone via WebSocket — zero cloud database, zero stored PII.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = workerCode,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = TelemetryMonoFontFamily,
                                fontSize = 10.sp
                            ),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        app.rynpace.github.data.platform.SecureClipboardHelper.copyPublicSetupText(
                            context = context,
                            label = "Rynpace Edge Router Script",
                            text = workerCode
                        )
                        showEdgeWorkerDialog = false
                        onShowMessage("Copied zero-DB Cloudflare Worker edge router script.")
                    }
                ) {
                    Text("Copy Worker Script")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEdgeWorkerDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun EndpointCopyRow(
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = HeroTextSecondary)
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = TelemetryMonoFontFamily),
                color = HydrationSky,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onCopy) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label", tint = HeroTextPrimary)
        }
    }
}

@Composable
private fun AddExternalMcpServerDialog(
    existing: ExternalMcpServerConfig?,
    onDismiss: () -> Unit,
    onSave: (ExternalMcpServerConfig) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var endpointUrl by remember { mutableStateOf(existing?.endpointUrl.orEmpty()) }
    var authToken by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add External MCP Server" else "Edit External MCP Server") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter a Streamable HTTP MCP server endpoint. Rynpace will call initialize + tools/list automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Server Name (e.g., Recipe MCP)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = endpointUrl,
                    onValueChange = {
                        endpointUrl = it
                        error = null
                    },
                    label = { Text("Endpoint URL (https://... or http://127.0.0.1...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = authToken,
                    onValueChange = { authToken = it },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    label = { Text("Bearer Token (Optional)") },
                    supportingText = {
                        if (existing != null) Text("Leave blank to keep the current token for the same URL. A different URL requires its own token.")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = FatRose) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val urlRes = AiUrlValidator.validateEndpoint(endpointUrl, allowLocalHttp = true)
                if (name.isBlank()) {
                    error = "Enter a name for this MCP server."
                } else if (urlRes.isFailure) {
                    error = urlRes.exceptionOrNull()?.localizedMessage
                } else {
                    onSave(
                        ExternalMcpServerConfig(
                            id = existing?.id ?: UUID.randomUUID().toString(),
                            name = name.trim(),
                            endpointUrl = urlRes.getOrThrow(),
                            authToken = authToken.trim().ifEmpty {
                                existing?.takeIf {
                                    it.endpointUrl.trimEnd('/') == urlRes.getOrThrow().trimEnd('/')
                                }?.authToken.orEmpty()
                            },
                            enabled = existing?.enabled ?: true
                        )
                    )
                }
            }) {
                Text("Connect & Discover")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
