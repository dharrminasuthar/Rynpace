package app.rynpace.github.data.ai

import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

enum class BridgeListenerState(val label: String) {
    STOPPED("Listener Stopped"),
    STARTING("Starting Listener..."),
    RUNNING("Listening"),
    BIND_FAILED("Bind Failed")
}

enum class BridgeHandlerCheckState(val label: String) {
    NOT_RUN("Not Checked"),
    PASSED("Handlers Passed"),
    FAILED("Handlers Failed")
}

enum class BridgeOverallReadiness(val label: String) {
    READY_REMOTE("Ready (Remote + Local)"),
    READY_LOCAL("Ready (Local Listener)"),
    HANDLERS_ONLY_NOT_SERVING("Handlers OK — Not Serving"),
    STARTING("Starting..."),
    NOT_READY("Not Ready")
}

data class BridgeDiagnosticReport(
    val listenerState: BridgeListenerState,
    val handlerCheckState: BridgeHandlerCheckState,
    val tunnelStatus: TunnelConnectionStatus,
    val exposureMode: BridgeExposureMode,
    val overallReadiness: BridgeOverallReadiness,
    val toolCount: Int,
    val summary: String,
    val detail: String
) {
    val isServingExternalRequests: Boolean
        get() = listenerState == BridgeListenerState.RUNNING

    val isReadyForConfiguredMode: Boolean
        get() = when (exposureMode) {
            BridgeExposureMode.CLOUD_DOMAIN -> overallReadiness == BridgeOverallReadiness.READY_REMOTE
            BridgeExposureMode.WIFI_LAN,
            BridgeExposureMode.LOOPBACK -> overallReadiness == BridgeOverallReadiness.READY_LOCAL
        }
}

data class BridgeRuntimeState(
    val isRunning: Boolean = false,
    val listenerState: BridgeListenerState = BridgeListenerState.STOPPED,
    val exposureMode: BridgeExposureMode = BridgeExposureMode.LOOPBACK,
    val publicDomain: String = "",
    val bindHost: String = "127.0.0.1",
    val lanIpAddress: String = "127.0.0.1",
    val port: Int = 8787,
    val lastError: String? = null,
    val tunnelStatus: TunnelConnectionStatus = TunnelConnectionStatus.IDLE,
    val tunnelStatusDetail: String = "Stateless outbound tunnel stopped",
    val tunnelLatencyMs: Long? = null,
    val proxiedRequestCount: Int = 0,
    val suggestedAlternateHandle: String? = null
) {
    fun remoteReadyFor(config: LocalBridgeConfig): Boolean =
        config.enabled && config.exposureMode == BridgeExposureMode.CLOUD_DOMAIN &&
            config.publicDomain == publicDomain && config.hasRelaySettings &&
            overallReadiness() == BridgeOverallReadiness.READY_REMOTE

    val localMcpEndpointUrl: String
        get() = "http://127.0.0.1:$port/mcp"

    val localRestBaseUrl: String
        get() = "http://127.0.0.1:$port/api/v1"

    val mcpEndpointUrl: String
        get() = if (exposureMode == BridgeExposureMode.CLOUD_DOMAIN && publicDomain.isNotBlank()) {
            "https://$publicDomain/mcp"
        } else {
            localMcpEndpointUrl
        }

    val restBaseUrl: String
        get() = if (exposureMode == BridgeExposureMode.CLOUD_DOMAIN && publicDomain.isNotBlank()) {
            "https://$publicDomain/api/v1"
        } else {
            localRestBaseUrl
        }

    val publicOriginUrl: String
        get() = if (exposureMode == BridgeExposureMode.CLOUD_DOMAIN && publicDomain.isNotBlank()) {
            "https://$publicDomain"
        } else {
            "http://127.0.0.1:$port"
        }

    fun overallReadiness(
        handlerCheckState: BridgeHandlerCheckState = BridgeHandlerCheckState.NOT_RUN
    ): BridgeOverallReadiness {
        return when (listenerState) {
            BridgeListenerState.STARTING -> BridgeOverallReadiness.STARTING
            BridgeListenerState.STOPPED,
            BridgeListenerState.BIND_FAILED -> {
                if (handlerCheckState == BridgeHandlerCheckState.PASSED) {
                    BridgeOverallReadiness.HANDLERS_ONLY_NOT_SERVING
                } else {
                    BridgeOverallReadiness.NOT_READY
                }
            }
            BridgeListenerState.RUNNING -> {
                if (handlerCheckState == BridgeHandlerCheckState.FAILED) {
                    BridgeOverallReadiness.NOT_READY
                } else if (exposureMode == BridgeExposureMode.CLOUD_DOMAIN &&
                    tunnelStatus == TunnelConnectionStatus.CONNECTED
                ) {
                    BridgeOverallReadiness.READY_REMOTE
                } else {
                    BridgeOverallReadiness.READY_LOCAL
                }
            }
        }
    }
}

/**
 * Lightweight zero-dependency embedded Kotlin HTTP/1.1 server + stateless WSS reverse-tunnel bridge exposing:
 * 1) MCP Streamable HTTP JSON-RPC 2.0 at POST /mcp
 * 2) REST API at GET/POST /api/v1/... plus /api/v1/openapi.json
 *
 * Zero-Database Privacy & Security model:
 * - 100% of user fitness data stays on-device in Room + Keystore-encrypted DataStore
 * - Dynamic per-user internet domains (e.g. https://frank.coremetric.io/mcp) route through a stateless
 *   outbound WSS reverse tunnel straight into this phone's local dispatcher
 * - Constant-time Bearer token check on all data & MCP routes (verified locally on-device)
 * - Free read access for authenticated agents; all writes enqueue into AgentApprovalCoordinator
 */
data class ScopedBridgeToken(
    val clientId: String,
    val label: String,
    val token: String,
    val scopes: Set<String>
) {
    override fun toString(): String =
        "ScopedBridgeToken(clientId=$clientId, label=$label, token=[REDACTED], scopes=$scopes)"
}

class LocalMcpRestBridgeServer(
    private val repository: CoreMetricRepository,
    private val approvalCoordinator: AgentApprovalCoordinator,
    private val serverSocketFactory: (Int, InetAddress) -> ServerSocket = { port, addr ->
        ServerSocket(port, 32, addr)
    },
    private val maxConcurrentConnections: Int = BridgeResourceBudgets.MAX_CONCURRENT_CONNECTIONS,
    private val socketReadTimeoutMs: Int = BridgeResourceBudgets.SOCKET_READ_TIMEOUT_MS,
    private val requestDispatchTimeoutMs: Long = BridgeResourceBudgets.REQUEST_DISPATCH_TIMEOUT_MS,
    baseHttpClient: okhttp3.OkHttpClient? = null
) {
    private val scopedTokenLock = Any()
    private val scopedTokens = LinkedHashMap<String, ScopedBridgeToken>()

    fun registerScopedToken(token: ScopedBridgeToken) {
        require(token.clientId.isNotBlank() && token.token.length >= 16) {
            "Scoped bridge token requires a clientId and at least 16 characters of entropy."
        }
        synchronized(scopedTokenLock) {
            scopedTokens[token.clientId] = token
        }
    }

    fun revokeScopedToken(clientId: String): Boolean = synchronized(scopedTokenLock) {
        scopedTokens.remove(clientId) != null
    }

    fun activeScopedTokens(): List<ScopedBridgeToken> = synchronized(scopedTokenLock) {
        scopedTokens.values.toList()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectionSemaphore = Semaphore(permits = maxConcurrentConnections.coerceAtLeast(1))
    private val activeClientJobs = ConcurrentHashMap.newKeySet<Job>()
    private val activeClientSockets = ConcurrentHashMap.newKeySet<Socket>()
    private val mcpSessionLock = Any()
    private val activeMcpSessions = LinkedHashSet<String>()
    private val failedAuthLock = Any()
    private val failedAuthTimestamps = ArrayDeque<Long>()
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    @Volatile
    private var activeConfig: LocalBridgeConfig = LocalBridgeConfig()
    @Volatile
    private var hasAppliedConfig: Boolean = false

    @Volatile
    internal var configApplyCountForTest: Int = 0
    @Volatile
    internal var socketRestartCountForTest: Int = 0

    private val _runtimeState = MutableStateFlow(
        BridgeRuntimeState()
    )
    val runtimeState: StateFlow<BridgeRuntimeState> = _runtimeState.asStateFlow()

    internal val tunnelClient = CoreMetricCloudTunnelClient(
        requestDispatcher = { incoming -> dispatchHttpRequest(incoming) },
        onAudit = { protocol, action, outcome ->
            approvalCoordinator.recordAudit(protocol, action, outcome)
        },
        requestDispatchTimeoutMs = requestDispatchTimeoutMs,
        baseHttpClient = baseHttpClient
    )

    internal fun activeMcpSessionCount(): Int = synchronized(mcpSessionLock) { activeMcpSessions.size }
    internal fun activeClientJobCount(): Int = activeClientJobs.size

    init {
        scope.launch {
            tunnelClient.state.collect { tState ->
                _runtimeState.update {
                    if (tState != tunnelClient.state.value) return@update it
                    it.copy(
                        tunnelStatus = tState.status,
                        tunnelStatusDetail = tState.detail,
                        tunnelLatencyMs = tState.latencyMs,
                        proxiedRequestCount = tState.proxiedRequests,
                        suggestedAlternateHandle = tState.suggestedAlternateHandle
                    )
                }
            }
        }
    }

    @Synchronized
    fun applyConfig(config: LocalBridgeConfig) = applySafeConfig(config.deviceSafe())

    private fun applySafeConfig(config: LocalBridgeConfig) {
        val current = activeConfig
        val alreadyMatchesState = hasAppliedConfig && current == config && (
            (!config.enabled && _runtimeState.value.listenerState == BridgeListenerState.STOPPED) ||
                (config.enabled && _runtimeState.value.listenerState == BridgeListenerState.RUNNING)
            )
        if (alreadyMatchesState) {
            return
        }

        hasAppliedConfig = true
        configApplyCountForTest += 1
        if (current.bearerToken != config.bearerToken) {
            synchronized(mcpSessionLock) { activeMcpSessions.clear() }
        }
        if (current.publicDomain != config.publicDomain || current.relayGatewayUrl != config.relayGatewayUrl ||
            current.exposureMode != config.exposureMode || current.bearerToken != config.bearerToken) {
            tunnelClient.disconnect()
            _runtimeState.update { it.copy(tunnelStatus = TunnelConnectionStatus.IDLE) }
        }
        activeConfig = config
        if (!config.enabled) {
            stopInternal()
            _runtimeState.update {
                it.copy(
                    exposureMode = config.exposureMode,
                    publicDomain = config.publicDomain
                )
            }
            return
        }

        val needsSocketRestart = _runtimeState.value.listenerState != BridgeListenerState.RUNNING ||
            current.port != config.port

        if (needsSocketRestart) {
            socketRestartCountForTest += 1
            stopSocketOnly()
            startSocketInternal(config)
        } else {
            _runtimeState.update {
                it.copy(
                    exposureMode = config.exposureMode,
                    publicDomain = config.publicDomain
                )
            }
        }

        val wantsCloudTunnel = config.exposureMode == BridgeExposureMode.CLOUD_DOMAIN &&
            config.hasRelaySettings
        val tunnelConfigChanged = current.exposureMode != config.exposureMode ||
            current.publicDomain != config.publicDomain ||
            current.relayGatewayUrl != config.relayGatewayUrl ||
            current.bearerToken != config.bearerToken ||
            !current.enabled

        if (wantsCloudTunnel) {
            if (tunnelConfigChanged || _runtimeState.value.tunnelStatus == TunnelConnectionStatus.IDLE) {
                tunnelClient.connect(config)
            }
        } else {
            tunnelClient.disconnect()
        }
    }

    @Synchronized
    fun reconnectCloudTunnel() {
        val config = activeConfig
        if (config.enabled && config.exposureMode == BridgeExposureMode.CLOUD_DOMAIN && config.hasRelaySettings) {
            tunnelClient.connect(config)
        }
    }

    @Synchronized
    fun stop() {
        activeConfig = activeConfig.copy(enabled = false)
        stopInternal()
    }

    @Synchronized
    fun shutdown() {
        stop()
        tunnelClient.shutdown()
        scope.cancel()
    }

    private fun startSocketInternal(config: LocalBridgeConfig) {
        val host = "127.0.0.1"
        val port = config.port.coerceIn(1024, 65535)
        val lanIp = host
        _runtimeState.update {
            it.copy(
                isRunning = false,
                listenerState = BridgeListenerState.STARTING,
                exposureMode = config.exposureMode,
                publicDomain = config.publicDomain,
                bindHost = host,
                lanIpAddress = lanIp,
                port = port,
                lastError = null
            )
        }
        try {
            val socket = serverSocketFactory(port, InetAddress.getByName(host))
            socket.reuseAddress = true
            serverSocket = socket
            _runtimeState.update {
                it.copy(
                    isRunning = true,
                    listenerState = BridgeListenerState.RUNNING,
                    exposureMode = config.exposureMode,
                    publicDomain = config.publicDomain,
                    bindHost = host,
                    lanIpAddress = lanIp,
                    port = port,
                    lastError = null
                )
            }
            val domainNote = if (config.publicDomain.isNotBlank()) " (${config.publicDomain})" else ""
            approvalCoordinator.recordAudit(
                protocol = "BRIDGE",
                action = "Server started on $host:$port$domainNote",
                outcome = "Listening for MCP & REST agents"
            )
            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        if (!connectionSemaphore.tryAcquire()) {
                            // Reject immediately when saturated instead of queueing unbounded coroutines (#171)
                            runCatching {
                                client.use { overloaded ->
                                    overloaded.soTimeout = 500
                                    val input = overloaded.getInputStream()
                                    val avail = input.available().coerceAtMost(4096)
                                    if (avail > 0) {
                                        input.read(ByteArray(avail))
                                    }
                                    writeHttpResponse(
                                        output = overloaded.getOutputStream(),
                                        statusCode = 503,
                                        statusText = "Service Unavailable",
                                        body = JSONObject().put("error", "Bridge is busy. Retry shortly.").toString()
                                    )
                                    runCatching { overloaded.shutdownOutput() }
                                }
                            }
                            continue
                        }
                        activeClientSockets.add(client)
                        val listener = this
                        scope.launchTrackedBridgeRequest(activeClientJobs, onFinished = {
                            activeClientSockets.remove(client)
                            runCatching { client.close() }
                            connectionSemaphore.release()
                        }) {
                            // stop() may have run between accept() and registration.
                            if (!listener.isActive || socket.isClosed) return@launchTrackedBridgeRequest
                            try {
                                handleClient(client)
                            } catch (_: java.io.IOException) {
                                // A disconnect or shutdown can close the socket during stream setup.
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: SocketException) {
                        break
                    } catch (_: Exception) {
                        // Keep accept loop alive on malformed client connection
                    }
                }
            }
        } catch (e: Exception) {
            runCatching { serverSocket?.close() }
            serverSocket = null
            val errMsg = "Could not bind $host:$port: ${e.localizedMessage ?: "port busy"}"
            _runtimeState.update {
                it.copy(
                    isRunning = false,
                    listenerState = BridgeListenerState.BIND_FAILED,
                    exposureMode = config.exposureMode,
                    publicDomain = config.publicDomain,
                    bindHost = host,
                    lanIpAddress = lanIp,
                    port = port,
                    lastError = errMsg
                )
            }
            approvalCoordinator.recordAudit(
                protocol = "BRIDGE",
                action = "Listener bind failed on $host:$port",
                outcome = errMsg
            )
        }
    }

    private fun stopSocketOnly() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeClientJobs.forEach { it.cancel() }
        activeClientJobs.clear()
        activeClientSockets.forEach { sock -> runCatching { sock.close() } }
        activeClientSockets.clear()
        _runtimeState.update {
            it.copy(
                isRunning = false,
                listenerState = BridgeListenerState.STOPPED,
                lastError = null
            )
        }
    }

    private fun stopInternal() {
        tunnelClient.disconnect()
        stopSocketOnly()
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = socketReadTimeoutMs.coerceAtLeast(250)
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()
            try {
                val req = when (val parsed = readHttpRequest(input)) {
                    is ParsedHttpResult.Empty -> return
                    is ParsedHttpResult.Error -> {
                        writeHttpResponse(output, parsed.statusCode, parsed.statusText, parsed.body)
                        return
                    }
                    is ParsedHttpResult.Ok -> parsed.request
                }
                val sanitizedSocketHeaders = req.headers.filterKeys { !it.equals("x-forwarded-host", ignoreCase = true) }
                val response = withTimeout(requestDispatchTimeoutMs.coerceAtLeast(100L)) {
                    dispatchHttpRequest(
                        BridgeIncomingRequest(
                            method = req.method,
                            path = req.path,
                            headers = sanitizedSocketHeaders,
                            body = req.body,
                            transportSource = "HTTP_SOCKET"
                        )
                    )
                }
                writeHttpResponse(
                    output = output,
                    statusCode = response.statusCode,
                    statusText = response.statusText,
                    body = response.body,
                    contentType = response.contentType,
                    extraHeaders = response.headers,
                    requestOrigin = req.headers["origin"]
                )
            } catch (_: SocketTimeoutException) {
                runCatching {
                    writeHttpResponse(
                        output = output,
                        statusCode = 408,
                        statusText = "Request Timeout",
                        body = JSONObject().put("error", "Request timed out.").toString()
                    )
                }
            } catch (_: TimeoutCancellationException) {
                runCatching {
                    writeHttpResponse(
                        output = output,
                        statusCode = 504,
                        statusText = "Gateway Timeout",
                        body = JSONObject().put("error", "Bridge request timed out.").toString()
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                runCatching {
                    writeHttpResponse(
                        output = output,
                        statusCode = 500,
                        statusText = "Internal Server Error",
                        body = JSONObject().put("error", "Internal bridge error.").toString()
                    )
                }
            }
        }
    }

    /**
     * Unified protocol-agnostic request dispatcher shared by BOTH:
     * 1) On-device TCP sockets (127.0.0.1 / Wi-Fi LAN / local cloudflared)
     * 2) Outbound stateless WSS reverse tunnel (https://<user>.coremetric.io)
     */
    suspend fun dispatchHttpRequest(req: BridgeIncomingRequest): BridgeHttpResponse {
        val normalizedHeaders = req.headers.entries.associate { (k, v) -> k.lowercase() to v }
        if (!BridgeSecurityPolicy.isTransportPermitted(req.transportSource, activeConfig)) {
            return BridgeHttpResponse(
                403,
                "Forbidden",
                JSONObject().put("error", "Remote tunnel transport is disabled in current bridge mode.").toString()
            )
        }
        val originHeader = normalizedHeaders["origin"]?.trim().orEmpty()
        if (originHeader.isNotBlank() && !isAllowedOrigin(originHeader)) {
            return BridgeHttpResponse(
                403,
                "Forbidden",
                JSONObject().put("error", "Origin is not permitted by Rynpace bridge.").toString()
            )
        }
        val corsHeaders = buildCorsHeaders(originHeader)
        val rawResponse = dispatchHttpRequestInternal(req, normalizedHeaders)
        return rawResponse.copy(headers = corsHeaders + rawResponse.headers)
    }

    private fun buildCorsHeaders(originHeader: String): Map<String, String> = buildMap {
        if (originHeader.isNotBlank() && isAllowedOrigin(originHeader)) {
            put("Access-Control-Allow-Origin", originHeader)
            put("Vary", "Origin")
        }
        put("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS")
        put("Access-Control-Allow-Headers", "Authorization, Content-Type, Mcp-Session-Id, MCP-Protocol-Version")
        put("Access-Control-Expose-Headers", "Mcp-Session-Id")
    }

    private suspend fun dispatchHttpRequestInternal(
        req: BridgeIncomingRequest,
        normalizedHeaders: Map<String, String>
    ): BridgeHttpResponse {
        val method = req.method.uppercase()
        if (method == "OPTIONS") {
            return BridgeHttpResponse(204, "No Content", "")
        }

        val path = req.path.substringBefore("?")
        val queryParams = parseQueryParams(req.path.substringAfter("?", ""))

        // Mode-scoped Host / X-Forwarded-Host guard (#169)
        BridgeSecurityPolicy.validateHostHeader(normalizedHeaders, activeConfig, req.transportSource)?.let { hostError ->
            return BridgeHttpResponse(
                421,
                "Misdirected Request",
                JSONObject().put("error", hostError).toString()
            )
        }

        // RFC 9728 OAuth 2.0 Protected Resource Metadata discovery (#268)
        if (method == "GET" && path == "/.well-known/oauth-protected-resource") {
            val state = _runtimeState.value
            val resourceUrl = state.mcpEndpointUrl.ifBlank { "http://127.0.0.1:${activeConfig.port}/mcp" }
            val metadata = JSONObject()
                .put("resource", resourceUrl)
                .put("bearer_methods_supported", JSONArray().put("header"))
                .put("scopes_supported", JSONArray(ALL_BRIDGE_SCOPES.sorted()))
                .put("mcp_protocol_versions_supported", JSONArray(SUPPORTED_MCP_PROTOCOL_VERSIONS))
            return BridgeHttpResponse(200, "OK", metadata.toString())
        }

        // Minimal public liveness probe: unauthenticated callers receive only basic liveness without
        // exposing bind host, exposure mode, domain, or internal endpoints (#169).
        if (method == "GET" && path == "/api/v1/health") {
            val authorized = resolveAuthorizedScopes(normalizedHeaders["authorization"]) != null
            val bodyObj = JSONObject()
                .put("status", "ok")
                .put("service", "Rynpace Bridge")
                .put("storageMode", "on_device_only")
            if (authorized) {
                val state = _runtimeState.value
                bodyObj
                    .put("version", "4.0")
                    .put("exposureMode", activeConfig.exposureMode.name)
                    .put("domain", activeConfig.publicDomain.ifBlank { state.bindHost })
                    .put("mcpEndpoint", state.mcpEndpointUrl)
                    .put("writeApprovalRequired", activeConfig.requireApprovalForWrites)
            }
            return BridgeHttpResponse(200, "OK", bodyObj.toString())
        }

        // Enforce sliding-window rate limit on failed Bearer auth attempts (#258)
        if (isAuthRateLimited()) {
            return BridgeHttpResponse(
                429,
                "Too Many Requests",
                JSONObject().put("error", "Too many failed authentication attempts. Retry shortly.").toString(),
                headers = mapOf("Retry-After" to "60")
            )
        }

        // Verify Bearer token locally on-device in constant time (primary or per-client scoped token)
        val grantedScopes = resolveAuthorizedScopes(normalizedHeaders["authorization"])
        if (grantedScopes == null) {
            recordFailedAuthAttempt()
            approvalCoordinator.recordAudit(
                protocol = if (path == "/mcp") "MCP" else "REST",
                action = "$method $path (${req.transportSource})",
                outcome = "401 Unauthorized"
            )
            return BridgeHttpResponse(
                401,
                "Unauthorized",
                JSONObject().put("error", "Missing or invalid Authorization: Bearer <token> header.").toString(),
                headers = mapOf(
                    "WWW-Authenticate" to "Bearer realm=\"Rynpace\", resource_metadata=\"/.well-known/oauth-protected-resource\""
                )
            )
        }

        val requiredScope = requiredRestScopeFor(method, path)
        if (requiredScope != null && requiredScope !in grantedScopes) {
            approvalCoordinator.recordAudit("REST", "$method $path (${req.transportSource})", "403 Insufficient Scope ($requiredScope)")
            return BridgeHttpResponse(
                403,
                "Forbidden",
                JSONObject().put("error", "Token lacks required scope: $requiredScope").toString(),
                headers = mapOf("WWW-Authenticate" to "Bearer error=\"insufficient_scope\", scope=\"$requiredScope\"")
            )
        }

        return when {
            path == "/mcp" && method == "POST" -> handleMcpPayload(req.body, req.transportSource, normalizedHeaders["mcp-session-id"], grantedScopes)
            path == "/mcp" && method == "DELETE" -> {
                val sid = normalizedHeaders["mcp-session-id"]
                if (!sid.isNullOrBlank()) {
                    synchronized(mcpSessionLock) { activeMcpSessions.remove(sid) }
                }
                BridgeHttpResponse(204, "No Content", "")
            }
            path == "/mcp" && method == "GET" -> {
                BridgeHttpResponse(
                    statusCode = 405,
                    statusText = "Method Not Allowed",
                    body = JSONObject().put("error", "Use POST /mcp for JSON-RPC 2.0 Streamable HTTP requests.").toString(),
                    headers = mapOf("Allow" to "POST, DELETE, OPTIONS")
                )
            }
            path == "/api/v1/openapi.json" && method == "GET" -> {
                BridgeHttpResponse(200, "OK", buildOpenApiSpec().toString())
            }
            path == "/api/v1/summary/today" && method == "GET" -> {
                val data = buildTodaySummaryJson()
                approvalCoordinator.recordAudit("REST", "GET /api/v1/summary/today", "200 OK")
                BridgeHttpResponse(200, "OK", data.toString())
            }
            path == "/api/v1/nutrition" && method == "GET" -> {
                val dateKey = queryParams["date"]?.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
                    ?: CoreMetricDomain.todayDateKey()
                val data = buildNutritionJson(dateKey)
                approvalCoordinator.recordAudit("REST", "GET /api/v1/nutrition?date=$dateKey", "200 OK")
                BridgeHttpResponse(200, "OK", data.toString())
            }
            path == "/api/v1/workouts" && method == "GET" -> {
                val limit = queryParams["limit"]?.toIntOrNull()?.coerceIn(1, 50) ?: 10
                val data = buildWorkoutsJson(limit)
                approvalCoordinator.recordAudit("REST", "GET /api/v1/workouts", "200 OK")
                BridgeHttpResponse(200, "OK", data.toString())
            }
            path == "/api/v1/biometrics" && method == "GET" -> {
                val data = buildBiometricsJson()
                approvalCoordinator.recordAudit("REST", "GET /api/v1/biometrics", "200 OK")
                BridgeHttpResponse(200, "OK", data.toString())
            }
            path == "/api/v1/recovery" && method == "GET" -> {
                val data = buildRecoveryJson()
                approvalCoordinator.recordAudit("REST", "GET /api/v1/recovery", "200 OK")
                BridgeHttpResponse(200, "OK", data.toString())
            }
            path.startsWith("/api/v1/approvals/") && method == "GET" -> {
                val id = path.removePrefix("/api/v1/approvals/").trim()
                val item = approvalCoordinator.getWriteStatus(id)
                if (item == null) {
                    BridgeHttpResponse(404, "Not Found", JSONObject().put("error", "Approval ID not found").toString())
                } else {
                    val resp = JSONObject()
                        .put("approvalId", item.id)
                        .put("actionType", item.actionType.name)
                        .put("title", item.title)
                        .put("status", item.status.name)
                    BridgeHttpResponse(200, "OK", resp.toString())
                }
            }
            method == "POST" && path == "/api/v1/logs/food" -> {
                handleRestWrite(PendingWriteActionType.LOG_FOOD, "REST API", req.body)
            }
            method == "POST" && path == "/api/v1/logs/water" -> {
                handleRestWrite(PendingWriteActionType.LOG_WATER, "REST API", req.body)
            }
            method == "POST" && path == "/api/v1/logs/workout" -> {
                handleRestWrite(PendingWriteActionType.LOG_WORKOUT, "REST API", req.body)
            }
            method == "POST" && path == "/api/v1/logs/weight" -> {
                handleRestWrite(PendingWriteActionType.LOG_WEIGHT, "REST API", req.body)
            }
            else -> {
                BridgeHttpResponse(
                    404,
                    "Not Found",
                    JSONObject().put("error", "Route not found: $method $path").toString()
                )
            }
        }
    }

    /**
     * Runs an in-process handler diagnostic (health + MCP tools/list) and combines it with live
     * socket listener state and relay tunnel state without conflating internal handler checks
     * with actual service/network readiness (#123).
     */
    suspend fun runDiagnosticCheck(): BridgeDiagnosticReport {
        val state = _runtimeState.value
        val domain = activeConfig.publicDomain.ifBlank { "${state.bindHost}:${state.port}" }

        val healthResp = dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "GET",
                path = "/api/v1/health",
                headers = mapOf("host" to domain, "x-forwarded-host" to domain),
                body = "",
                transportSource = "SELF-TEST"
            )
        )
        if (healthResp.statusCode != 200) {
            val detail = "Internal health handler returned HTTP ${healthResp.statusCode}."
            return BridgeDiagnosticReport(
                listenerState = state.listenerState,
                handlerCheckState = BridgeHandlerCheckState.FAILED,
                tunnelStatus = state.tunnelStatus,
                exposureMode = state.exposureMode,
                overallReadiness = state.overallReadiness(BridgeHandlerCheckState.FAILED),
                toolCount = 0,
                summary = "Handler check failed (HTTP ${healthResp.statusCode})",
                detail = detail
            )
        }

        val mcpResp = dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "POST",
                path = "/mcp",
                headers = mapOf(
                    "host" to domain,
                    "x-forwarded-host" to domain,
                    "authorization" to "Bearer ${activeConfig.bearerToken}"
                ),
                body = """{"jsonrpc":"2.0","id":"selftest","method":"tools/list","params":{}}""",
                transportSource = "SELF-TEST"
            )
        )
        if (mcpResp.statusCode != 200) {
            val detail = "Internal MCP auth/handler check returned HTTP ${mcpResp.statusCode}."
            return BridgeDiagnosticReport(
                listenerState = state.listenerState,
                handlerCheckState = BridgeHandlerCheckState.FAILED,
                tunnelStatus = state.tunnelStatus,
                exposureMode = state.exposureMode,
                overallReadiness = state.overallReadiness(BridgeHandlerCheckState.FAILED),
                toolCount = 0,
                summary = "MCP handler check failed (HTTP ${mcpResp.statusCode})",
                detail = detail
            )
        }

        val toolCount = runCatching {
            JSONObject(mcpResp.body).getJSONObject("result").getJSONArray("tools").length()
        }.getOrDefault(0)

        val readiness = state.overallReadiness(BridgeHandlerCheckState.PASSED)
        val localBind = "${state.bindHost}:${state.port}"
        val (summary, detail) = when (readiness) {
            BridgeOverallReadiness.READY_REMOTE ->
                "Ready (Remote + Local): $domain live • $toolCount MCP tools & REST handlers passed." to
                    "Local listener bound on $localBind and WSS relay connected for https://$domain."
            BridgeOverallReadiness.READY_LOCAL -> {
                if (state.exposureMode == BridgeExposureMode.CLOUD_DOMAIN) {
                    "Local listener active for $domain ($toolCount MCP tools), remote relay ${state.tunnelStatus.label} — not yet reachable externally." to
                        "Internal handlers passed and local socket is listening on $localBind, but cloud relay is ${state.tunnelStatus.label}."
                } else {
                    "Ready (Local): Listening on $localBind for $domain • $toolCount MCP tools & REST handlers passed." to
                        "Internal handlers passed and local HTTP socket is accepting requests on $localBind."
                }
            }
            BridgeOverallReadiness.HANDLERS_ONLY_NOT_SERVING -> {
                val reason = state.lastError?.takeIf { it.isNotBlank() } ?: state.listenerState.label
                "Internal handlers OK for $domain ($toolCount MCP tools) — NOT serving ($reason)." to
                    "In-process route handlers responded, but the HTTP listener is ${state.listenerState.label}. External clients cannot connect until the bridge is listening."
            }
            BridgeOverallReadiness.STARTING ->
                "Internal handlers OK for $domain ($toolCount MCP tools) — listener starting..." to
                    "Wait for the local socket to finish binding on $localBind."
            BridgeOverallReadiness.NOT_READY ->
                "Bridge not ready for $domain (${state.listenerState.label})." to
                    "Listener state: ${state.listenerState.label}."
        }

        return BridgeDiagnosticReport(
            listenerState = state.listenerState,
            handlerCheckState = BridgeHandlerCheckState.PASSED,
            tunnelStatus = state.tunnelStatus,
            exposureMode = state.exposureMode,
            overallReadiness = readiness,
            toolCount = toolCount,
            summary = summary,
            detail = detail
        )
    }

    /**
     * Backward-compatible wrapper returning handler check result with honest listener/relay readiness text.
     */
    suspend fun runSelfTest(): Result<String> {
        val report = runDiagnosticCheck()
        return if (report.handlerCheckState == BridgeHandlerCheckState.FAILED) {
            Result.failure(IllegalStateException(report.detail))
        } else {
            Result.success(report.summary)
        }
    }

    private fun handleRestWrite(
        type: PendingWriteActionType,
        source: String,
        body: String
    ): BridgeHttpResponse {
        val rawJson = runCatching { JSONObject(body) }.getOrNull()
            ?: return BridgeHttpResponse(400, "Bad Request", JSONObject().put("error", "Invalid JSON body.").toString())
        val json = AiActionProposalParser.sanitizeWritePayload(type, rawJson, source)
            ?: return BridgeHttpResponse(400, "Bad Request", JSONObject().put("error", "Invalid or malformed write payload.").toString())
        val (title, summary) = describeWriteRequest(type, json)
        val queued = approvalCoordinator.enqueueWrite(
            source = source,
            actionType = type,
            title = title,
            summary = summary,
            payloadJson = json.toString()
        )
        val resp = JSONObject()
            .put("status", "pending_approval")
            .put("approvalId", queued.id)
            .put("message", "Queued for user approval in Rynpace.")
            .put("checkStatusUrl", "/api/v1/approvals/${queued.id}")
        return BridgeHttpResponse(202, "Accepted", resp.toString())
    }

    private suspend fun handleMcpPayload(
        body: String,
        transportSource: String,
        sessionId: String?,
        grantedScopes: Set<String> = ALL_BRIDGE_SCOPES
    ): BridgeHttpResponse {
        val trimmed = body.trim()
        if (trimmed.startsWith("[")) {
            val batch = runCatching { JSONArray(trimmed) }.getOrNull()
                ?: return BridgeHttpResponse(400, "Bad Request", jsonRpcError(JSONObject.NULL, -32700, "Parse error"))
            if (batch.length() == 0) {
                return BridgeHttpResponse(400, "Bad Request", jsonRpcError(JSONObject.NULL, -32600, "Invalid Request: empty batch"))
            }
            if (batch.length() > BridgeResourceBudgets.MAX_MCP_BATCH_SIZE) {
                return BridgeHttpResponse(
                    400,
                    "Bad Request",
                    jsonRpcError(JSONObject.NULL, -32600, "Batch exceeds maximum size of ${BridgeResourceBudgets.MAX_MCP_BATCH_SIZE}.")
                )
            }
            val replies = JSONArray()
            val mergedHeaders = mutableMapOf<String, String>()
            for (i in 0 until batch.length()) {
                val item = batch.optJSONObject(i)
                if (item == null) {
                    replies.put(JSONObject(jsonRpcError(JSONObject.NULL, -32600, "Invalid Request")))
                    continue
                }
                val singleResp = handleSingleMcpObject(item, transportSource, sessionId, grantedScopes)
                mergedHeaders.putAll(singleResp.headers)
                if (singleResp.body.isNotBlank()) {
                    replies.put(JSONObject(singleResp.body))
                }
            }
            return if (replies.length() == 0) {
                BridgeHttpResponse(202, "Accepted", "", headers = mergedHeaders)
            } else {
                BridgeHttpResponse(200, "OK", replies.toString(), headers = mergedHeaders)
            }
        }

        val reqJson = runCatching { JSONObject(trimmed) }.getOrNull()
            ?: return BridgeHttpResponse(400, "Bad Request", jsonRpcError(JSONObject.NULL, -32700, "Parse error"))
        return handleSingleMcpObject(reqJson, transportSource, sessionId, grantedScopes)
    }

    private suspend fun handleSingleMcpObject(
        reqJson: JSONObject,
        transportSource: String,
        sessionId: String?,
        grantedScopes: Set<String> = ALL_BRIDGE_SCOPES
    ): BridgeHttpResponse {
        val jsonRpcVersion = reqJson.optString("jsonrpc")
        if (jsonRpcVersion.isNotBlank() && jsonRpcVersion != "2.0") {
            return BridgeHttpResponse(400, "Bad Request", jsonRpcError(reqJson.opt("id") ?: JSONObject.NULL, -32600, "Unsupported jsonrpc version"))
        }
        val hasId = reqJson.has("id") && !reqJson.isNull("id")
        val id = if (hasId) reqJson.get("id") else JSONObject.NULL
        val method = reqJson.optString("method")
        val params = reqJson.optJSONObject("params") ?: JSONObject()

        if (method.isBlank()) {
            return BridgeHttpResponse(400, "Bad Request", jsonRpcError(id, -32600, "Invalid Request: missing method"))
        }

        // Validate Mcp-Session-Id against activeMcpSessions to prevent response header injection
        // and reject terminated/unknown sessions per MCP Streamable HTTP spec (#258).
        val validatedSessionId: String? = if (method == "initialize" || sessionId.isNullOrBlank()) {
            null
        } else {
            val cleanSid = sessionId.trim()
            val isActive = isSafeHeaderValue(cleanSid) && synchronized(mcpSessionLock) {
                cleanSid in activeMcpSessions
            }
            if (!isActive) {
                return BridgeHttpResponse(
                    404,
                    "Not Found",
                    jsonRpcError(id, -32001, "Unknown or expired MCP session. Re-run initialize.")
                )
            }
            cleanSid
        }

        // JSON-RPC 2.0 notifications (no id) MUST NOT produce a JSON-RPC reply body
        if (!hasId || method.startsWith("notifications/")) {
            if (method == "notifications/initialized") {
                approvalCoordinator.recordAudit("MCP", "notifications/initialized", "Client ready")
            }
            return BridgeHttpResponse(202, "Accepted", "")
        }

        val sessionHeaders = if (validatedSessionId != null) mapOf("Mcp-Session-Id" to validatedSessionId) else emptyMap()

        return when (method) {
            "initialize" -> {
                val newSessionId = UUID.randomUUID().toString()
                synchronized(mcpSessionLock) {
                    while (activeMcpSessions.size >= BridgeResourceBudgets.MAX_ACTIVE_MCP_SESSIONS) {
                        val oldest = activeMcpSessions.iterator()
                        if (oldest.hasNext()) {
                            oldest.next()
                            oldest.remove()
                        } else break
                    }
                    activeMcpSessions.add(newSessionId)
                }
                val negotiatedVersion = negotiateProtocolVersion(params.optString("protocolVersion"))
                val result = JSONObject()
                    .put("protocolVersion", negotiatedVersion)
                    .put(
                        "capabilities",
                        JSONObject()
                            .put("tools", JSONObject().put("listChanged", false))
                            .put("resources", JSONObject().put("subscribe", false).put("listChanged", false))
                            .put("prompts", JSONObject().put("listChanged", false))
                    )
                    .put(
                        "serverInfo",
                        JSONObject()
                            .put("name", "Rynpace")
                            .put("version", "4.0")
                            .put("domain", activeConfig.publicDomain.ifBlank { "127.0.0.1" })
                    )
                approvalCoordinator.recordAudit("MCP", "initialize ($transportSource, $negotiatedVersion)", "Session initialized")
                BridgeHttpResponse(
                    statusCode = 200,
                    statusText = "OK",
                    body = jsonRpcSuccess(id, result),
                    headers = mapOf(
                        "Mcp-Session-Id" to newSessionId,
                        "MCP-Protocol-Version" to negotiatedVersion
                    )
                )
            }

            "ping" -> BridgeHttpResponse(200, "OK", jsonRpcSuccess(id, JSONObject()), headers = sessionHeaders)

            "tools/list" -> {
                val result = JSONObject().put("tools", buildMcpToolsSchema())
                approvalCoordinator.recordAudit("MCP", "tools/list", "Listed 12 tools")
                BridgeHttpResponse(200, "OK", jsonRpcSuccess(id, result), headers = sessionHeaders)
            }

            "prompts/list" -> {
                val prompts = JSONArray()
                    .put(
                        JSONObject()
                            .put("name", "daily_coaching_checkin")
                            .put("description", "Review today's calories, protein, hydration, steps, and muscle recovery.")
                    )
                    .put(
                        JSONObject()
                            .put("name", "log_meal_proposal")
                            .put("description", "Draft a food log proposal for human approval in Rynpace.")
                            .put(
                                "arguments",
                                JSONArray().put(
                                    JSONObject()
                                        .put("name", "mealDescription")
                                        .put("description", "Natural language description of the meal to log.")
                                        .put("required", false)
                                )
                            )
                    )
                BridgeHttpResponse(200, "OK", jsonRpcSuccess(id, JSONObject().put("prompts", prompts)), headers = sessionHeaders)
            }

            "prompts/get" -> {
                val promptName = params.optString("name").trim()
                val promptArgs = params.optJSONObject("arguments") ?: JSONObject()
                val promptResult = when (promptName) {
                    "daily_coaching_checkin" -> {
                        val messages = JSONArray().put(
                            JSONObject()
                                .put("role", "user")
                                .put(
                                    "content",
                                    JSONObject()
                                        .put("type", "text")
                                        .put(
                                            "text",
                                            "Call get_today_summary and get_muscle_recovery, then give a concise coaching check-in covering calories, remaining protein, hydration, steps, and which muscle groups are ready to train."
                                        )
                                )
                        )
                        JSONObject()
                            .put("description", "Review today's calories, protein, hydration, steps, and muscle recovery.")
                            .put("messages", messages)
                    }
                    "log_meal_proposal" -> {
                        val mealText = promptArgs.optString("mealDescription").trim()
                            .ifBlank { "the meal I describe next" }
                        val messages = JSONArray().put(
                            JSONObject()
                                .put("role", "user")
                                .put(
                                    "content",
                                    JSONObject()
                                        .put("type", "text")
                                        .put(
                                            "text",
                                            "Estimate realistic calories and macros for $mealText and call propose_log_food so I can review and approve it in Rynpace."
                                        )
                                )
                        )
                        JSONObject()
                            .put("description", "Draft a food log proposal for human approval in Rynpace.")
                            .put("messages", messages)
                    }
                    else -> {
                        return BridgeHttpResponse(200, "OK", jsonRpcError(id, -32602, "Unknown prompt: $promptName"), headers = sessionHeaders)
                    }
                }
                approvalCoordinator.recordAudit("MCP", "prompts/get ($promptName)", "200 OK")
                BridgeHttpResponse(200, "OK", jsonRpcSuccess(id, promptResult), headers = sessionHeaders)
            }

            "resources/templates/list" -> {
                val templates = JSONArray()
                    .put(
                        JSONObject()
                            .put("uriTemplate", "rynpace://nutrition/{dateKey}")
                            .put("name", "Daily Nutrition by Date")
                            .put("description", "Food diary and macro summary for a YYYY-MM-DD date key.")
                            .put("mimeType", "application/json")
                    )
                BridgeHttpResponse(
                    200,
                    "OK",
                    jsonRpcSuccess(id, JSONObject().put("resourceTemplates", templates)),
                    headers = sessionHeaders
                )
            }

            "resources/list" -> {
                val resources = JSONArray()
                    .put(mcpResource("rynpace://summary/today", "Today Summary", "Live daily calories, protein, water, steps, and workout summary"))
                    .put(mcpResource("rynpace://profile/goals", "Nutrition Goals", "Daily calorie, macro, and hydration targets"))
                    .put(mcpResource("rynpace://workouts/recent", "Recent Workouts", "Latest logged strength workouts and sets"))
                    .put(mcpResource("rynpace://recovery/muscles", "Muscle Recovery", "Per-muscle-group recovery readiness percentages"))
                BridgeHttpResponse(200, "OK", jsonRpcSuccess(id, JSONObject().put("resources", resources)), headers = sessionHeaders)
            }

            "resources/read" -> {
                val uri = params.optString("uri")
                val normalizedUri = if (uri.startsWith("coremetric://")) {
                    "rynpace://" + uri.removePrefix("coremetric://")
                } else uri
                val requiredResourceScope = requiredMcpResourceScopeFor(normalizedUri)
                if (requiredResourceScope != null && requiredResourceScope !in grantedScopes) {
                    approvalCoordinator.recordAudit("MCP", "resources/read ($uri)", "403 Insufficient Scope ($requiredResourceScope)")
                    return BridgeHttpResponse(
                        403,
                        "Forbidden",
                        jsonRpcError(id, -32003, "Token lacks required scope: $requiredResourceScope"),
                        headers = sessionHeaders + ("WWW-Authenticate" to "Bearer error=\"insufficient_scope\", scope=\"$requiredResourceScope\"")
                    )
                }
                val payload = when {
                    normalizedUri == "rynpace://summary/today" -> buildTodaySummaryJson().toString()
                    normalizedUri == "rynpace://profile/goals" -> buildNutritionJson(CoreMetricDomain.todayDateKey()).optJSONObject("targets")?.toString() ?: "{}"
                    normalizedUri == "rynpace://workouts/recent" -> buildWorkoutsJson(10).toString()
                    normalizedUri == "rynpace://recovery/muscles" -> buildRecoveryJson().toString()
                    normalizedUri.startsWith("rynpace://nutrition/") -> {
                        val dateKey = normalizedUri.removePrefix("rynpace://nutrition/").trim()
                        if (!DATE_KEY_REGEX.matches(dateKey)) {
                            return BridgeHttpResponse(200, "OK", jsonRpcError(id, -32602, "Invalid dateKey format (expected YYYY-MM-DD)"), headers = sessionHeaders)
                        }
                        buildNutritionJson(dateKey).toString()
                    }
                    else -> {
                        return BridgeHttpResponse(200, "OK", jsonRpcError(id, -32602, "Unknown resource URI: $uri"), headers = sessionHeaders)
                    }
                }
                approvalCoordinator.recordAudit("MCP", "resources/read ($uri)", "200 OK")
                val contents = JSONArray().put(
                    JSONObject()
                        .put("uri", uri)
                        .put("mimeType", "application/json")
                        .put("text", payload)
                )
                BridgeHttpResponse(200, "OK", jsonRpcSuccess(id, JSONObject().put("contents", contents)), headers = sessionHeaders)
            }

            "tools/call" -> {
                val toolName = params.optString("name")
                val args = params.optJSONObject("arguments") ?: JSONObject()
                val reqScope = requiredMcpToolScopeFor(toolName)
                if (reqScope != null && reqScope !in grantedScopes) {
                    approvalCoordinator.recordAudit("MCP", "tools/call: $toolName", "403 Insufficient Scope ($reqScope)")
                    return BridgeHttpResponse(
                        403,
                        "Forbidden",
                        jsonRpcError(id, -32003, "Token lacks required scope: $reqScope"),
                        headers = sessionHeaders + ("WWW-Authenticate" to "Bearer error=\"insufficient_scope\", scope=\"$reqScope\"")
                    )
                }
                val toolOutput = executeMcpTool(toolName, args)
                BridgeHttpResponse(200, "OK", jsonRpcSuccess(id, toolOutput), headers = sessionHeaders)
            }

            else -> BridgeHttpResponse(200, "OK", jsonRpcError(id, -32601, "Method not found: $method"), headers = sessionHeaders)
        }
    }

    private suspend fun executeMcpTool(toolName: String, args: JSONObject): JSONObject {
        return try {
            val textResult = when (toolName) {
                "get_today_summary" -> {
                    approvalCoordinator.recordAudit("MCP", "tools/call: get_today_summary", "Read OK")
                    buildTodaySummaryJson().toString()
                }
                "get_nutrition_logs" -> {
                    val rawDate = args.optString("dateKey").trim()
                    val dateKey = if (rawDate.isBlank()) {
                        CoreMetricDomain.todayDateKey()
                    } else {
                        require(DATE_KEY_REGEX.matches(rawDate)) { "Invalid dateKey format (expected YYYY-MM-DD)." }
                        rawDate
                    }
                    approvalCoordinator.recordAudit("MCP", "tools/call: get_nutrition_logs", "Read OK ($dateKey)")
                    buildNutritionJson(dateKey).toString()
                }
                "get_workout_history" -> {
                    val limit = args.optInt("limit", 10).coerceIn(1, 30)
                    approvalCoordinator.recordAudit("MCP", "tools/call: get_workout_history", "Read OK ($limit)")
                    buildWorkoutsJson(limit).toString()
                }
                "get_muscle_recovery" -> {
                    approvalCoordinator.recordAudit("MCP", "tools/call: get_muscle_recovery", "Read OK")
                    buildRecoveryJson().toString()
                }
                "get_biometrics_and_prs" -> {
                    approvalCoordinator.recordAudit("MCP", "tools/call: get_biometrics_and_prs", "Read OK")
                    buildBiometricsJson().toString()
                }
                "get_saved_routines" -> {
                    approvalCoordinator.recordAudit("MCP", "tools/call: get_saved_routines", "Read OK")
                    buildSavedRoutinesJson().toString()
                }
                "get_approval_status" -> {
                    val id = args.optString("approvalId")
                    val item = approvalCoordinator.getWriteStatus(id)
                    JSONObject().apply {
                        put("approvalId", id)
                        put("status", item?.status?.name ?: "NOT_FOUND")
                        if (item != null) put("title", item.title)
                    }.toString()
                }
                "propose_log_food" -> enqueueMcpWrite(PendingWriteActionType.LOG_FOOD, args)
                "propose_log_water" -> enqueueMcpWrite(PendingWriteActionType.LOG_WATER, args)
                "propose_log_workout" -> enqueueMcpWrite(PendingWriteActionType.LOG_WORKOUT, args)
                "propose_log_weight" -> enqueueMcpWrite(PendingWriteActionType.LOG_WEIGHT, args)
                "propose_save_routine" -> enqueueMcpWrite(PendingWriteActionType.SAVE_ROUTINE, args)
                else -> return mcpToolTextResult("Unknown tool: $toolName", isError = true)
            }
            mcpToolTextResult(textResult, isError = false)
        } catch (e: Exception) {
            mcpToolTextResult("Tool execution error: ${e.localizedMessage ?: "invalid arguments"}", isError = true)
        }
    }

    private fun enqueueMcpWrite(type: PendingWriteActionType, args: JSONObject): String {
        val safeArgs = AiActionProposalParser.sanitizeWritePayload(type, args, "MCP Agent")
            ?: throw IllegalArgumentException("Invalid or malformed arguments for ${type.label}.")
        val (title, summary) = describeWriteRequest(type, safeArgs)
        val queued = approvalCoordinator.enqueueWrite(
            source = "MCP Agent",
            actionType = type,
            title = title,
            summary = summary,
            payloadJson = safeArgs.toString()
        )
        return JSONObject()
            .put("status", "pending_approval")
            .put("approvalId", queued.id)
            .put("message", "Write proposal queued for explicit user approval in Rynpace. Ask the user to approve or check status with get_approval_status.")
            .toString()
    }

    private suspend fun buildTodaySummaryJson(): JSONObject {
        val today = CoreMetricDomain.todayDateKey()
        val foods = repository.observeFoodLogsForDate(today).first()
        val profile = repository.observeConfiguredNutritionProfile().first()
        val hydration = repository.observeHydrationForDate(today).first()
        val steps = repository.observeStepsForDate(today).first()
        val workouts = repository.getWorkoutsByDateOnce(today)
        val exerciseBurn = repository.observeExerciseCaloriesForDate(today).first()

        return JSONObject().apply {
            put("date", today)
            put("hasNutritionTargets", profile != null)
            put("caloriesConsumed", foods.sumOf { it.calories }.roundToInt())
            put("calorieTarget", profile?.calorieTarget ?: JSONObject.NULL)
            put("exerciseCaloriesBurned", exerciseBurn)
            put("proteinG", foods.sumOf { it.proteinG }.roundToInt())
            put("proteinTargetG", profile?.proteinTargetG ?: JSONObject.NULL)
            put("carbsG", foods.sumOf { it.carbsG }.roundToInt())
            put("carbsTargetG", profile?.carbsTargetG ?: JSONObject.NULL)
            put("fatG", foods.sumOf { it.fatG }.roundToInt())
            put("fatTargetG", profile?.fatTargetG ?: JSONObject.NULL)
            put("waterMl", hydration.sumOf { it.amountMl })
            put("waterTargetMl", profile?.waterTargetMl ?: JSONObject.NULL)
            put("steps", steps.steps)
            put("stepGoal", steps.goalSteps)
            put("workoutsToday", workouts.size)
            put("workoutVolumeTodayKg", workouts.sumOf { it.session.totalVolumeKg }.roundToInt())
        }
    }

    private suspend fun buildNutritionJson(dateKey: String): JSONObject {
        val foods = repository.observeFoodLogsForDate(dateKey).first()
        val profile = repository.observeConfiguredNutritionProfile().first()
        val items = JSONArray()
        foods.forEach { f ->
            items.put(
                JSONObject()
                    .put("name", f.name)
                    .put("brand", f.brand)
                    .put("mealSlot", f.mealSlot)
                    .put("servingGrams", f.servingGrams)
                    .put("calories", f.calories.roundToInt())
                    .put("proteinG", f.proteinG)
                    .put("carbsG", f.carbsG)
                    .put("fatG", f.fatG)
            )
        }
        return JSONObject()
            .put("date", dateKey)
            .put("hasNutritionTargets", profile != null)
            .put(
                "targets",
                if (profile != null) {
                    JSONObject()
                        .put("calories", profile.calorieTarget)
                        .put("proteinG", profile.proteinTargetG)
                        .put("carbsG", profile.carbsTargetG)
                        .put("fatG", profile.fatTargetG)
                        .put("waterMl", profile.waterTargetMl)
                } else {
                    JSONObject.NULL
                }
            )
            .put("items", items)
    }

    private suspend fun buildWorkoutsJson(limit: Int): JSONObject {
        val sessions = repository.getWorkoutsOnce().take(limit)
        val arr = JSONArray()
        sessions.forEach { w ->
            val setsArr = JSONArray()
            w.sets.forEach { s ->
                setsArr.put(
                    JSONObject()
                        .put("exercise", s.exerciseName)
                        .put("muscleGroup", s.muscleGroup)
                        .put("weightKg", s.weightKg)
                        .put("reps", s.reps)
                        .put("setType", s.setType)
                )
            }
            arr.put(
                JSONObject()
                    .put("title", w.session.title)
                    .put("date", w.session.dateKey)
                    .put("durationMinutes", w.session.durationMinutes)
                    .put("totalVolumeKg", w.session.totalVolumeKg.roundToInt())
                    .put("sets", setsArr)
            )
        }
        return JSONObject().put("workouts", arr)
    }

    private suspend fun buildBiometricsJson(): JSONObject {
        val bio = repository.getAllBiometricsOnce().take(15)
        val arr = JSONArray()
        bio.forEach { b ->
            arr.put(
                JSONObject()
                    .put("date", b.dateKey)
                    .put("weightKg", b.weightKg)
                    .put("bodyFatPct", b.bodyFatPct)
                    .put("waistCm", b.waistCm)
                    .put("restingHrBpm", b.restingHrBpm)
                    .put("sleepHours", b.sleepHours)
            )
        }
        val workouts = repository.getWorkoutsOnce()
        val prs = workouts.flatMap { it.sets }
            .filter { it.setType != "WARMUP" && it.weightKg > 0.0 }
            .groupBy { it.exerciseName }
            .mapValues { (_, list) -> list.maxOf { CoreMetricDomain.estimateOneRepMaxKg(it.weightKg, it.reps) } }
            .entries.sortedByDescending { it.value }.take(10)
        val prObj = JSONObject()
        prs.forEach { (ex, est1rm) -> prObj.put(ex, (est1rm * 10.0).roundToInt() / 10.0) }
        return JSONObject().put("biometrics", arr).put("estimated1RmKg", prObj)
    }

    private suspend fun buildRecoveryJson(): JSONObject {
        val sessions = repository.getWorkoutsOnce()
        val recovery = CoreMetricDomain.computeMuscleRecovery(sessions)
        val arr = JSONArray()
        recovery.forEach { r ->
            arr.put(
                JSONObject()
                    .put("muscleGroup", r.muscleGroup)
                    .put("recoveryPercent", r.recoveryPercent)
                    .put("status", r.statusLabel)
            )
        }
        return JSONObject().put("muscles", arr)
    }

    private suspend fun buildSavedRoutinesJson(): JSONObject {
        val routines = repository.observeRoutines().first()
        val arr = JSONArray()
        routines.forEach { r ->
            val exArr = JSONArray()
            CoreMetricDomain.decodeRoutineSpec(r.exercisesSpec).forEach { spec ->
                exArr.put(
                    JSONObject()
                        .put("name", spec.name)
                        .put("muscleGroup", spec.muscleGroup)
                        .put("targetSets", spec.targetSets)
                )
            }
            arr.put(
                JSONObject()
                    .put("name", r.name)
                    .put("splitTag", r.splitTag)
                    .put("exercises", exArr)
            )
        }
        return JSONObject().put("routines", arr)
    }

    private fun resolveAuthorizedScopes(authHeader: String?): Set<String>? {
        if (authHeader.isNullOrBlank() || !authHeader.startsWith("Bearer ", ignoreCase = true)) return null
        val providedBytes = authHeader.substring(7).trim().toByteArray(Charsets.UTF_8)
        if (providedBytes.isEmpty()) return null
        val primary = activeConfig.bearerToken
        if (primary.isNotBlank() && MessageDigest.isEqual(providedBytes, primary.toByteArray(Charsets.UTF_8))) {
            return ALL_BRIDGE_SCOPES
        }
        val candidates = synchronized(scopedTokenLock) { scopedTokens.values.toList() }
        var matchedScopes: Set<String>? = null
        for (candidate in candidates) {
            if (MessageDigest.isEqual(providedBytes, candidate.token.toByteArray(Charsets.UTF_8))) {
                matchedScopes = candidate.scopes
            }
        }
        return matchedScopes
    }

    private fun requiredRestScopeFor(method: String, path: String): String? = when {
        path == "/api/v1/summary/today" && method == "GET" -> "read:summary"
        path == "/api/v1/nutrition" && method == "GET" -> "read:nutrition"
        (path == "/api/v1/workouts" || path == "/api/v1/recovery" || path == "/api/v1/routines") && method == "GET" -> "read:workouts"
        path == "/api/v1/biometrics" && method == "GET" -> "read:biometrics"
        (path.startsWith("/api/v1/logs/") || path.startsWith("/api/v1/proposals")) && method == "POST" -> "propose:write"
        else -> null
    }

    private fun requiredMcpToolScopeFor(toolName: String): String? = when (toolName) {
        "get_today_summary" -> "read:summary"
        "get_nutrition_logs" -> "read:nutrition"
        "get_workout_history", "get_muscle_recovery", "get_saved_routines" -> "read:workouts"
        "get_biometrics_and_prs" -> "read:biometrics"
        "propose_log_food",
        "propose_log_water",
        "propose_log_workout",
        "propose_log_weight",
        "propose_save_routine",
        "propose_log_biometric",
        "propose_create_routine" -> "propose:write"
        else -> null
    }

    private fun requiredMcpResourceScopeFor(normalizedUri: String): String? = when {
        normalizedUri == "rynpace://summary/today" -> "read:summary"
        normalizedUri == "rynpace://profile/goals" || normalizedUri.startsWith("rynpace://nutrition/") -> "read:nutrition"
        normalizedUri == "rynpace://workouts/recent" || normalizedUri == "rynpace://recovery/muscles" -> "read:workouts"
        else -> null
    }

    private fun isAuthorized(authHeader: String?): Boolean = resolveAuthorizedScopes(authHeader) != null

    private fun isAllowedOrigin(origin: String): Boolean {
        return BridgeSecurityPolicy.isAllowedOrigin(origin, activeConfig)
    }

    private data class SimpleHttpRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String
    )

    private sealed class ParsedHttpResult {
        data object Empty : ParsedHttpResult()
        data class Ok(val request: SimpleHttpRequest) : ParsedHttpResult()
        data class Error(val statusCode: Int, val statusText: String, val body: String) : ParsedHttpResult()
    }

    private fun readHttpRequest(input: BufferedInputStream): ParsedHttpResult {
        val headerBytes = ByteArrayOutputStream()
        var matched = 0
        var requestLineEnded = false
        while (headerBytes.size() < BridgeResourceBudgets.MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return ParsedHttpResult.Empty
            headerBytes.write(b)
            if (!requestLineEnded) {
                if (b == '\n'.code) {
                    requestLineEnded = true
                } else if (headerBytes.size() > BridgeResourceBudgets.MAX_REQUEST_LINE_BYTES) {
                    return ParsedHttpResult.Error(
                        414,
                        "URI Too Long",
                        JSONObject().put("error", "Request line exceeded size limit.").toString()
                    )
                }
            }
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                else -> 0
            }
            if (matched == 4) break
        }
        if (matched != 4) {
            return ParsedHttpResult.Error(
                431,
                "Request Header Fields Too Large",
                JSONObject().put("error", "HTTP headers exceeded size limit.").toString()
            )
        }
        val headerText = headerBytes.toString("UTF-8")
        val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return ParsedHttpResult.Empty
        if (lines[0].toByteArray(Charsets.UTF_8).size > BridgeResourceBudgets.MAX_REQUEST_LINE_BYTES) {
            return ParsedHttpResult.Error(
                414,
                "URI Too Long",
                JSONObject().put("error", "Request line exceeded size limit.").toString()
            )
        }
        val firstParts = lines[0].split(" ")
        if (firstParts.size < 2) {
            return ParsedHttpResult.Error(400, "Bad Request", JSONObject().put("error", "Malformed HTTP request line.").toString())
        }
        if (lines.size - 1 > BridgeResourceBudgets.MAX_HEADER_COUNT) {
            return ParsedHttpResult.Error(
                431,
                "Request Header Fields Too Large",
                JSONObject().put("error", "Too many HTTP headers.").toString()
            )
        }
        val method = firstParts[0].uppercase()
        val path = firstParts[1]
        val headers = mutableMapOf<String, String>()
        for (line in lines.drop(1)) {
            if (!isSafeHeaderValue(line)) {
                return ParsedHttpResult.Error(
                    400,
                    "Bad Request",
                    JSONObject().put("error", "Malformed HTTP header containing control characters.").toString()
                )
            }
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase()
                val value = line.substring(idx + 1).trim()
                if (key.isNotEmpty() && isSafeHeaderValue(key) && isSafeHeaderValue(value)) {
                    headers[key] = value
                }
            }
        }

        val transferEncoding = headers["transfer-encoding"].orEmpty().lowercase()
        val bodyStr = if (transferEncoding.contains("chunked")) {
            when (val chunked = readChunkedBody(input)) {
                is ChunkedReadResult.Ok -> chunked.body
                is ChunkedReadResult.TooLarge -> return ParsedHttpResult.Error(
                    413,
                    "Payload Too Large",
                    JSONObject().put("error", "Chunked request body exceeded size limit.").toString()
                )
                is ChunkedReadResult.Malformed -> return ParsedHttpResult.Error(
                    400,
                    "Bad Request",
                    JSONObject().put("error", "Malformed chunked request body.").toString()
                )
            }
        } else {
            val contentLengthHeader = headers["content-length"]
            val rawLength = if (contentLengthHeader == null) {
                0L
            } else {
                contentLengthHeader.trim().toLongOrNull()
                    ?: return ParsedHttpResult.Error(
                        400,
                        "Bad Request",
                        JSONObject().put("error", "Invalid Content-Length header.").toString()
                    )
            }
            if (rawLength < 0L) {
                return ParsedHttpResult.Error(
                    400,
                    "Bad Request",
                    JSONObject().put("error", "Negative Content-Length header.").toString()
                )
            }
            if (rawLength > BridgeResourceBudgets.MAX_BODY_BYTES.toLong()) {
                return ParsedHttpResult.Error(
                    413,
                    "Payload Too Large",
                    JSONObject().put("error", "Request body exceeded size limit.").toString()
                )
            }
            val contentLength = rawLength.toInt()
            val bodyBytes = ByteArray(contentLength)
            var readTotal = 0
            while (readTotal < contentLength) {
                val count = input.read(bodyBytes, readTotal, contentLength - readTotal)
                if (count <= 0) break
                readTotal += count
            }
            String(bodyBytes, 0, readTotal, Charsets.UTF_8)
        }

        return ParsedHttpResult.Ok(
            SimpleHttpRequest(
                method = method,
                path = path,
                headers = headers,
                body = bodyStr
            )
        )
    }

    private fun isSafeHeaderValue(value: String): Boolean {
        for (ch in value) {
            if (ch == '\r' || ch == '\n' || ch == '\u0000' || (ch.code < 0x20 && ch != '\t') || ch.code == 0x7F) {
                return false
            }
        }
        return true
    }

    private fun isAuthRateLimited(nowMs: Long = System.currentTimeMillis()): Boolean = synchronized(failedAuthLock) {
        val cutoff = nowMs - 60_000L
        while (failedAuthTimestamps.isNotEmpty() && failedAuthTimestamps.first() < cutoff) {
            failedAuthTimestamps.removeFirst()
        }
        failedAuthTimestamps.size >= BridgeResourceBudgets.MAX_FAILED_AUTH_PER_MINUTE
    }

    private fun recordFailedAuthAttempt(nowMs: Long = System.currentTimeMillis()) = synchronized(failedAuthLock) {
        val cutoff = nowMs - 60_000L
        while (failedAuthTimestamps.isNotEmpty() && failedAuthTimestamps.first() < cutoff) {
            failedAuthTimestamps.removeFirst()
        }
        failedAuthTimestamps.addLast(nowMs)
    }

    private sealed class ChunkedReadResult {
        data class Ok(val body: String) : ChunkedReadResult()
        data object TooLarge : ChunkedReadResult()
        data object Malformed : ChunkedReadResult()
    }

    private fun readChunkedBody(input: BufferedInputStream): ChunkedReadResult {
        val out = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readCrLfLine(input) ?: return ChunkedReadResult.Malformed
            val hex = sizeLine.substringBefore(";").trim()
            if (hex.isEmpty() || hex.length > 12) return ChunkedReadResult.Malformed
            val chunkSizeLong = hex.toLongOrNull(16) ?: return ChunkedReadResult.Malformed
            if (chunkSizeLong < 0L) return ChunkedReadResult.Malformed
            if (chunkSizeLong == 0L) {
                // Consume trailing headers until blank line
                var trailerCount = 0
                while (trailerCount < BridgeResourceBudgets.MAX_HEADER_COUNT) {
                    val trailer = readCrLfLine(input)
                    if (trailer.isNullOrEmpty()) break
                    trailerCount++
                }
                break
            }
            val remainingBudget = BridgeResourceBudgets.MAX_BODY_BYTES.toLong() - out.size().toLong()
            if (chunkSizeLong > remainingBudget) return ChunkedReadResult.TooLarge
            val chunkSize = chunkSizeLong.toInt()
            val buf = ByteArray(chunkSize)
            var read = 0
            while (read < chunkSize) {
                val n = input.read(buf, read, chunkSize - read)
                if (n <= 0) return ChunkedReadResult.Malformed
                read += n
            }
            out.write(buf, 0, read)
            readCrLfLine(input) // Trailing CRLF after chunk payload
        }
        return ChunkedReadResult.Ok(out.toString("UTF-8"))
    }

    private fun readCrLfLine(input: BufferedInputStream): String? {
        val line = ByteArrayOutputStream()
        while (line.size() < BridgeResourceBudgets.MAX_REQUEST_LINE_BYTES) {
            val b = input.read()
            if (b == -1) return if (line.size() == 0) null else line.toString("UTF-8")
            if (b == '\r'.code) {
                val next = input.read()
                if (next == '\n'.code || next == -1) break
                line.write(b)
                line.write(next)
            } else if (b == '\n'.code) {
                break
            } else {
                line.write(b)
            }
        }
        return if (line.size() >= BridgeResourceBudgets.MAX_REQUEST_LINE_BYTES) null else line.toString("UTF-8")
    }

    private fun writeHttpResponse(
        output: OutputStream,
        statusCode: Int,
        statusText: String,
        body: String,
        contentType: String = "application/json; charset=utf-8",
        extraHeaders: Map<String, String> = emptyMap(),
        requestOrigin: String? = null
    ) {
        val noBody = CoreMetricCloudTunnelClient.isNullBodyStatus(statusCode)
        val bodyBytes = if (noBody) ByteArray(0) else body.toByteArray(Charsets.UTF_8)
        val mergedHeaders = LinkedHashMap<String, String>()
        if (!requestOrigin.isNullOrBlank() && isSafeHeaderValue(requestOrigin) && isAllowedOrigin(requestOrigin)) {
            mergedHeaders["Access-Control-Allow-Origin"] = requestOrigin
            mergedHeaders["Vary"] = "Origin"
        }
        mergedHeaders["Access-Control-Allow-Methods"] = "GET, POST, DELETE, OPTIONS"
        mergedHeaders["Access-Control-Allow-Headers"] = "Authorization, Content-Type, Mcp-Session-Id, MCP-Protocol-Version"
        mergedHeaders["Access-Control-Expose-Headers"] = "Mcp-Session-Id"
        extraHeaders.forEach { (k, v) ->
            if (!isSafeHeaderValue(k) || !isSafeHeaderValue(v)) return@forEach
            if (!noBody || (!k.equals("content-type", ignoreCase = true) && !k.equals("content-length", ignoreCase = true))) {
                mergedHeaders[k] = v
            }
        }

        val safeStatusText = statusText.replace("\r", "").replace("\n", "")
        val safeContentType = contentType.replace("\r", "").replace("\n", "")
        val headers = buildString {
            append("HTTP/1.1 $statusCode $safeStatusText\r\n")
            if (!noBody) {
                append("Content-Type: $safeContentType\r\n")
                append("Content-Length: ${bodyBytes.size}\r\n")
            }
            append("X-Content-Type-Options: nosniff\r\n")
            mergedHeaders.forEach { (k, v) ->
                append("$k: $v\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.UTF_8))
        if (!noBody && bodyBytes.isNotEmpty()) output.write(bodyBytes)
        output.flush()
    }

    private fun parseQueryParams(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return raw.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault(pair.substring(0, idx))
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault(pair.substring(idx + 1))
                k to v
            } else {
                null
            }
        }.toMap()
    }

    private fun jsonRpcSuccess(id: Any, result: JSONObject): String =
        JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result).toString()

    private fun jsonRpcError(id: Any, code: Int, message: String): String =
        JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", id)
            .put("error", JSONObject().put("code", code).put("message", message))
            .toString()

    private fun mcpToolTextResult(text: String, isError: Boolean): JSONObject =
        JSONObject()
            .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
            .put("isError", isError)

    private fun mcpResource(uri: String, name: String, description: String): JSONObject =
        JSONObject()
            .put("uri", uri)
            .put("name", name)
            .put("description", description)
            .put("mimeType", "application/json")

    private fun buildMcpToolsSchema(): JSONArray {
        val workoutSetItemSchema = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put("exerciseName", JSONObject().put("type", "string"))
                    .put("muscleGroup", JSONObject().put("type", "string"))
                    .put("weightKg", JSONObject().put("type", "number"))
                    .put("reps", JSONObject().put("type", "integer"))
                    .put("rpe", JSONObject().put("type", "number"))
                    .put("setType", JSONObject().put("type", "string"))
            )
            .put("required", JSONArray().put("exerciseName").put("reps"))

        val routineExerciseItemSchema = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put("name", JSONObject().put("type", "string"))
                    .put("muscleGroup", JSONObject().put("type", "string"))
                    .put("targetSets", JSONObject().put("type", "integer"))
            )
            .put("required", JSONArray().put("name"))

        return JSONArray()
            .put(toolSchema("get_today_summary", "Get live summary of today's calories, macros, water, steps, and workouts.", emptyList(), readOnly = true))
            .put(toolSchema("get_nutrition_logs", "Get detailed logged foods and macro targets for a date (YYYY-MM-DD).", listOf("dateKey" to "string"), readOnly = true))
            .put(toolSchema("get_workout_history", "Get recent strength workout sessions and sets.", listOf("limit" to "integer"), readOnly = true))
            .put(toolSchema("get_muscle_recovery", "Get current recovery percentage per muscle group.", emptyList(), readOnly = true))
            .put(toolSchema("get_biometrics_and_prs", "Get recent body weight/fat check-ins and estimated 1RM PRs.", emptyList(), readOnly = true))
            .put(toolSchema("get_saved_routines", "Get saved reusable workout routines.", emptyList(), readOnly = true))
            .put(toolSchema("get_approval_status", "Check whether the user approved or rejected a queued write proposal.", listOf("approvalId" to "string"), listOf("approvalId"), readOnly = true))
            .put(toolSchema("propose_log_food", "Queue a food entry for user approval in Rynpace Fuel.", listOf("name" to "string", "calories" to "number", "proteinG" to "number", "carbsG" to "number", "fatG" to "number", "mealSlot" to "string", "dateKey" to "string"), listOf("name", "calories"), readOnly = false))
            .put(toolSchema("propose_log_water", "Queue a water intake addition (in mL) for user approval.", listOf("amountMl" to "integer", "dateKey" to "string"), listOf("amountMl"), readOnly = false))
            .put(toolSchema("propose_log_workout", "Queue a strength workout with sets for user approval.", listOf("title" to "string", "durationMinutes" to "integer", "sets" to "array", "dateKey" to "string"), listOf("title", "sets"), readOnly = false, arrayItemSchemas = mapOf("sets" to workoutSetItemSchema)))
            .put(toolSchema("propose_log_weight", "Queue a body weight (kg) or body fat % check-in for user approval.", listOf("weightKg" to "number", "bodyFatPct" to "number", "dateKey" to "string"), listOf("weightKg"), readOnly = false))
            .put(toolSchema("propose_save_routine", "Queue a new workout routine template for user approval.", listOf("name" to "string", "splitTag" to "string", "exercises" to "array"), listOf("name", "exercises"), readOnly = false, arrayItemSchemas = mapOf("exercises" to routineExerciseItemSchema)))
    }

    private fun toolSchema(
        name: String,
        description: String,
        props: List<Pair<String, String>>,
        required: List<String> = emptyList(),
        readOnly: Boolean = false,
        arrayItemSchemas: Map<String, JSONObject> = emptyMap()
    ): JSONObject {
        val propsObj = JSONObject()
        props.forEach { (k, t) ->
            val propDef = JSONObject().put("type", t)
            if (t == "array") {
                propDef.put("items", arrayItemSchemas[k] ?: JSONObject().put("type", "object"))
            }
            propsObj.put(k, propDef)
        }
        val reqArr = JSONArray().apply { required.forEach { put(it) } }
        return JSONObject()
            .put("name", name)
            .put("description", description)
            .put(
                "annotations",
                JSONObject()
                    .put("readOnlyHint", readOnly)
                    .put("destructiveHint", false)
                    .put("idempotentHint", readOnly)
                    .put("openWorldHint", false)
            )
            .put(
                "inputSchema",
                JSONObject()
                    .put("type", "object")
                    .put("properties", propsObj)
                    .put("required", reqArr)
            )
    }

    fun buildOpenApiSpec(): JSONObject {
        val serverUrl = _runtimeState.value.publicOriginUrl
        val serverDesc = if (activeConfig.exposureMode == BridgeExposureMode.CLOUD_DOMAIN && activeConfig.publicDomain.isNotBlank()) {
            "Per-user on-device Rynpace domain (stateless reverse tunnel, zero cloud DB)"
        } else {
            "Local on-device Rynpace bridge"
        }

        fun jsonContent(schema: JSONObject): JSONObject =
            JSONObject().put("application/json", JSONObject().put("schema", schema))

        fun schemaRef(name: String): JSONObject =
            JSONObject().put("\$ref", "#/components/schemas/$name")

        fun responseObj(description: String, schema: JSONObject? = null): JSONObject =
            JSONObject().apply {
                put("description", description)
                if (schema != null) put("content", jsonContent(schema))
            }

        val errorRef = schemaRef("ErrorResponse")
        val pendingRef = schemaRef("PendingApprovalResponse")

        fun standardAuthResponses(
            okCode: String = "200",
            okDesc: String,
            okSchema: JSONObject? = JSONObject().put("type", "object"),
            includeBadRequest: Boolean = false,
            includeNotFound: Boolean = false
        ): JSONObject = JSONObject().apply {
            put(okCode, responseObj(okDesc, okSchema))
            if (includeBadRequest) put("400", responseObj("Invalid request payload", errorRef))
            put("401", responseObj("Missing or invalid Bearer token", errorRef))
            if (includeNotFound) put("404", responseObj("Resource not found", errorRef))
        }

        val componentsSchemas = JSONObject()
            .put(
                "ErrorResponse",
                JSONObject()
                    .put("type", "object")
                    .put("properties", JSONObject().put("error", JSONObject().put("type", "string")))
                    .put("required", JSONArray().put("error"))
            )
            .put(
                "PendingApprovalResponse",
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put("status", JSONObject().put("type", "string").put("example", "pending_approval"))
                            .put("approvalId", JSONObject().put("type", "string"))
                            .put("message", JSONObject().put("type", "string"))
                            .put("checkStatusUrl", JSONObject().put("type", "string"))
                    )
                    .put("required", JSONArray().put("status").put("approvalId").put("message").put("checkStatusUrl"))
            )
            .put(
                "ApprovalStatusResponse",
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put("approvalId", JSONObject().put("type", "string"))
                            .put("actionType", JSONObject().put("type", "string"))
                            .put("title", JSONObject().put("type", "string"))
                            .put("status", JSONObject().put("type", "string"))
                    )
                    .put("required", JSONArray().put("approvalId").put("actionType").put("title").put("status"))
            )
            .put(
                "FoodLogRequest",
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put("name", JSONObject().put("type", "string"))
                            .put("calories", JSONObject().put("type", "number"))
                            .put("proteinG", JSONObject().put("type", "number"))
                            .put("carbsG", JSONObject().put("type", "number"))
                            .put("fatG", JSONObject().put("type", "number"))
                            .put("servingGrams", JSONObject().put("type", "number"))
                            .put("mealSlot", JSONObject().put("type", "string"))
                            .put("dateKey", JSONObject().put("type", "string"))
                    )
            )
            .put(
                "WaterLogRequest",
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put("amountMl", JSONObject().put("type", "integer"))
                            .put("dateKey", JSONObject().put("type", "string"))
                    )
                    .put("required", JSONArray().put("amountMl"))
            )
            .put(
                "WorkoutLogRequest",
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put("title", JSONObject().put("type", "string"))
                            .put("durationMinutes", JSONObject().put("type", "integer"))
                            .put("dateKey", JSONObject().put("type", "string"))
                            .put(
                                "sets",
                                JSONObject()
                                    .put("type", "array")
                                    .put(
                                        "items",
                                        JSONObject()
                                            .put("type", "object")
                                            .put(
                                                "properties",
                                                JSONObject()
                                                    .put("exerciseName", JSONObject().put("type", "string"))
                                                    .put("muscleGroup", JSONObject().put("type", "string"))
                                                    .put("weightKg", JSONObject().put("type", "number"))
                                                    .put("reps", JSONObject().put("type", "integer"))
                                                    .put("setType", JSONObject().put("type", "string"))
                                            )
                                    )
                            )
                    )
                    .put("required", JSONArray().put("title").put("sets"))
            )
            .put(
                "WeightLogRequest",
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put("weightKg", JSONObject().put("type", "number"))
                            .put("bodyFatPct", JSONObject().put("type", "number"))
                            .put("dateKey", JSONObject().put("type", "string"))
                    )
                    .put("required", JSONArray().put("weightKg"))
            )
            .put(
                "McpJsonRpcRequest",
                JSONObject()
                    .put("type", "object")
                    .put(
                        "properties",
                        JSONObject()
                            .put("jsonrpc", JSONObject().put("type", "string").put("example", "2.0"))
                            .put("id", JSONObject().put("type", "string"))
                            .put("method", JSONObject().put("type", "string"))
                            .put("params", JSONObject().put("type", "object"))
                    )
                    .put("required", JSONArray().put("jsonrpc").put("method"))
            )

        val mcpSessionHeaderParam = JSONObject()
            .put("name", "Mcp-Session-Id")
            .put("in", "header")
            .put("required", false)
            .put("schema", JSONObject().put("type", "string"))

        val paths = JSONObject()
            .put(
                "/mcp",
                JSONObject()
                    .put(
                        "post",
                        JSONObject()
                            .put("operationId", "invokeMcpJsonRpc")
                            .put("summary", "MCP Streamable HTTP JSON-RPC 2.0 endpoint")
                            .put("parameters", JSONArray().put(mcpSessionHeaderParam))
                            .put(
                                "requestBody",
                                JSONObject()
                                    .put("required", true)
                                    .put("content", jsonContent(schemaRef("McpJsonRpcRequest")))
                            )
                            .put(
                                "responses",
                                JSONObject()
                                    .put("200", responseObj("JSON-RPC 2.0 response", JSONObject().put("type", "object")))
                                    .put("202", responseObj("Accepted JSON-RPC notification (no body)"))
                                    .put("400", responseObj("Malformed JSON-RPC request", errorRef))
                                    .put("401", responseObj("Missing or invalid Bearer token", errorRef))
                            )
                    )
                    .put(
                        "delete",
                        JSONObject()
                            .put("operationId", "closeMcpSession")
                            .put("summary", "Terminate an active MCP session")
                            .put("parameters", JSONArray().put(mcpSessionHeaderParam))
                            .put(
                                "responses",
                                JSONObject()
                                    .put("204", responseObj("Session closed (no content)"))
                                    .put("401", responseObj("Missing or invalid Bearer token", errorRef))
                            )
                    )
            )
            .put(
                "/api/v1/health",
                JSONObject().put(
                    "get",
                    JSONObject()
                        .put("operationId", "getBridgeHealth")
                        .put("summary", "Public liveness check (no personal fitness data)")
                        .put("security", JSONArray())
                        .put("responses", JSONObject().put("200", responseObj("Bridge status payload", JSONObject().put("type", "object"))))
                )
            )
            .put(
                "/api/v1/openapi.json",
                JSONObject().put(
                    "get",
                    JSONObject()
                        .put("operationId", "getOpenApiSpec")
                        .put("summary", "Export OpenAPI 3.0.3 schema for supported connector operations")
                        .put("responses", standardAuthResponses(okDesc = "OpenAPI 3.0.3 JSON document"))
                )
            )
            .put(
                "/api/v1/summary/today",
                JSONObject().put(
                    "get",
                    JSONObject()
                        .put("operationId", "getTodaySummary")
                        .put("summary", "Today's fitness & nutrition summary")
                        .put("responses", standardAuthResponses(okDesc = "Today's macro, water, step, and workout summary"))
                )
            )
            .put(
                "/api/v1/nutrition",
                JSONObject().put(
                    "get",
                    JSONObject()
                        .put("operationId", "getNutritionLogs")
                        .put("summary", "Logged foods and nutrition targets")
                        .put(
                            "parameters",
                            JSONArray().put(
                                JSONObject()
                                    .put("name", "date")
                                    .put("in", "query")
                                    .put("required", false)
                                    .put("description", "Date in YYYY-MM-DD format (defaults to today)")
                                    .put("schema", JSONObject().put("type", "string").put("pattern", "^\\d{4}-\\d{2}-\\d{2}$"))
                            )
                        )
                        .put("responses", standardAuthResponses(okDesc = "Logged nutrition items and configured targets"))
                )
            )
            .put(
                "/api/v1/workouts",
                JSONObject().put(
                    "get",
                    JSONObject()
                        .put("operationId", "getWorkoutHistory")
                        .put("summary", "Recent strength workouts")
                        .put(
                            "parameters",
                            JSONArray().put(
                                JSONObject()
                                    .put("name", "limit")
                                    .put("in", "query")
                                    .put("required", false)
                                    .put("description", "Maximum number of workouts to return (1-50, default 10)")
                                    .put("schema", JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 50))
                            )
                        )
                        .put("responses", standardAuthResponses(okDesc = "Recent workout sessions and sets"))
                )
            )
            .put(
                "/api/v1/biometrics",
                JSONObject().put(
                    "get",
                    JSONObject()
                        .put("operationId", "getBiometricsAndPrs")
                        .put("summary", "Body weight logs & estimated 1RM PRs")
                        .put("responses", standardAuthResponses(okDesc = "Recent biometrics and estimated 1RM records"))
                )
            )
            .put(
                "/api/v1/recovery",
                JSONObject().put(
                    "get",
                    JSONObject()
                        .put("operationId", "getMuscleRecovery")
                        .put("summary", "Muscle recovery readiness")
                        .put("responses", standardAuthResponses(okDesc = "Per-muscle-group recovery readiness"))
                )
            )
            .put(
                "/api/v1/approvals/{approvalId}",
                JSONObject().put(
                    "get",
                    JSONObject()
                        .put("operationId", "getApprovalStatus")
                        .put("summary", "Check approval status of a queued write request")
                        .put(
                            "parameters",
                            JSONArray().put(
                                JSONObject()
                                    .put("name", "approvalId")
                                    .put("in", "path")
                                    .put("required", true)
                                    .put("schema", JSONObject().put("type", "string"))
                            )
                        )
                        .put(
                            "responses",
                            standardAuthResponses(
                                okDesc = "Current approval status",
                                okSchema = schemaRef("ApprovalStatusResponse"),
                                includeNotFound = true
                            )
                        )
                )
            )
            .put(
                "/api/v1/logs/food",
                JSONObject().put(
                    "post",
                    JSONObject()
                        .put("operationId", "queueFoodLog")
                        .put("summary", "Queue food log (requires user approval)")
                        .put("requestBody", JSONObject().put("required", true).put("content", jsonContent(schemaRef("FoodLogRequest"))))
                        .put("responses", standardAuthResponses(okCode = "202", okDesc = "Queued for user approval", okSchema = pendingRef, includeBadRequest = true))
                )
            )
            .put(
                "/api/v1/logs/water",
                JSONObject().put(
                    "post",
                    JSONObject()
                        .put("operationId", "queueWaterLog")
                        .put("summary", "Queue water log (requires user approval)")
                        .put("requestBody", JSONObject().put("required", true).put("content", jsonContent(schemaRef("WaterLogRequest"))))
                        .put("responses", standardAuthResponses(okCode = "202", okDesc = "Queued for user approval", okSchema = pendingRef, includeBadRequest = true))
                )
            )
            .put(
                "/api/v1/logs/workout",
                JSONObject().put(
                    "post",
                    JSONObject()
                        .put("operationId", "queueWorkoutLog")
                        .put("summary", "Queue workout log (requires user approval)")
                        .put("requestBody", JSONObject().put("required", true).put("content", jsonContent(schemaRef("WorkoutLogRequest"))))
                        .put("responses", standardAuthResponses(okCode = "202", okDesc = "Queued for user approval", okSchema = pendingRef, includeBadRequest = true))
                )
            )
            .put(
                "/api/v1/logs/weight",
                JSONObject().put(
                    "post",
                    JSONObject()
                        .put("operationId", "queueWeightLog")
                        .put("summary", "Queue weight log (requires user approval)")
                        .put("requestBody", JSONObject().put("required", true).put("content", jsonContent(schemaRef("WeightLogRequest"))))
                        .put("responses", standardAuthResponses(okCode = "202", okDesc = "Queued for user approval", okSchema = pendingRef, includeBadRequest = true))
                )
            )

        return JSONObject()
            .put("openapi", SUPPORTED_OPENAPI_VERSION)
            .put(
                "info",
                JSONObject()
                    .put("title", "Rynpace Personal Agent API (${activeConfig.publicDomain.ifBlank { "Local" }})")
                    .put("version", "4.0")
                    .put("description", "On-device MCP Streamable HTTP & REST connector API. Reads require Bearer authentication; all writes enqueue for explicit on-device user approval.")
            )
            .put(
                "servers",
                JSONArray().put(
                    JSONObject()
                        .put("url", serverUrl)
                        .put("description", serverDesc)
                )
            )
            .put(
                "security",
                JSONArray().put(JSONObject().put("bearerAuth", JSONArray()))
            )
            .put(
                "components",
                JSONObject()
                    .put(
                        "securitySchemes",
                        JSONObject().put(
                            "bearerAuth",
                            JSONObject()
                                .put("type", "http")
                                .put("scheme", "bearer")
                                .put("bearerFormat", "Opaque Token")
                        )
                    )
                    .put("schemas", componentsSchemas)
            )
            .put("paths", paths)
    }

    companion object {
        const val SUPPORTED_OPENAPI_VERSION = "3.0.3"
        val SUPPORTED_MCP_PROTOCOL_VERSIONS: List<String> = listOf(
            "2025-11-25",
            "2025-06-18",
            "2025-03-26"
        )
        val ALL_BRIDGE_SCOPES: Set<String> = setOf(
            "read:summary",
            "read:nutrition",
            "read:workouts",
            "read:biometrics",
            "propose:write"
        )
        private val DATE_KEY_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

        fun negotiateProtocolVersion(requested: String?): String {
            val clean = requested?.trim().orEmpty()
            if (clean.isBlank()) return "2025-03-26"
            return if (clean in SUPPORTED_MCP_PROTOCOL_VERSIONS) clean else SUPPORTED_MCP_PROTOCOL_VERSIONS.first()
        }

        private const val MAX_CONCURRENT_CONNECTIONS = BridgeResourceBudgets.MAX_CONCURRENT_CONNECTIONS
        private const val MAX_HEADER_BYTES = BridgeResourceBudgets.MAX_HEADER_BYTES
        private const val MAX_BODY_BYTES = BridgeResourceBudgets.MAX_BODY_BYTES

        fun describeWriteRequest(type: PendingWriteActionType, json: JSONObject): Pair<String, String> = when (type) {
            PendingWriteActionType.LOG_FOOD -> {
                val items = json.optJSONArray("items")
                if (items != null && items.length() > 0) {
                    val totalKcal = (0 until items.length()).sumOf { items.optJSONObject(it)?.optDouble("calories", 0.0) ?: 0.0 }.roundToInt()
                    val totalP = (0 until items.length()).sumOf { items.optJSONObject(it)?.optDouble("proteinG", 0.0) ?: 0.0 }.roundToInt()
                    "Log ${items.length()} Food Item(s)" to "$totalKcal kcal • ${totalP}g protein"
                } else {
                    val name = json.optString("name", "Food Entry")
                    val kcal = json.optDouble("calories", 0.0).roundToInt()
                    val p = json.optDouble("proteinG", 0.0).roundToInt()
                    name to "$kcal kcal • ${p}g P • ${json.optString("mealSlot", "LUNCH")}"
                }
            }
            PendingWriteActionType.ADD_GROCERY_ITEMS -> {
                val items = json.optJSONArray("items") ?: json.optJSONArray("groceries")
                val count = items?.length() ?: 0
                val previewNames = buildList {
                    if (items != null) {
                        for (i in 0 until minOf(count, 4)) {
                            val el = items.opt(i)
                            val n = when (el) {
                                is JSONObject -> el.optString("name").trim()
                                is String -> el.trim()
                                else -> ""
                            }
                            if (n.isNotBlank()) add(n)
                        }
                    }
                }
                val suffix = if (count > previewNames.size) " +${count - previewNames.size} more" else ""
                val summary = if (previewNames.isNotEmpty()) {
                    "Adds to Grocery List: ${previewNames.joinToString(", ")}$suffix"
                } else {
                    "Adds $count item(s) to Grocery List"
                }
                "Add $count Grocery Item(s)" to summary
            }
            PendingWriteActionType.EXTERNAL_MCP_TOOL -> {
                val serverName = json.optString("serverName", "External MCP").ifBlank { "External MCP" }
                val toolName = json.optString("toolName", "tool").ifBlank { "tool" }
                val argsPreview = (json.optJSONObject("arguments")?.toString() ?: "{}").take(140)
                "Run $toolName on $serverName" to "External action with parameters: $argsPreview"
            }
            PendingWriteActionType.LOG_WATER -> {
                val ml = json.optInt("amountMl", 250)
                "Add $ml mL Water" to "Hydration entry for ${json.optString("dateKey").ifBlank { "today" }}"
            }
            PendingWriteActionType.LOG_WORKOUT -> {
                val title = json.optString("title", "Workout Session")
                val sets = json.optJSONArray("sets")?.length() ?: 0
                title to "$sets sets • ${json.optInt("durationMinutes", 45)} min"
            }
            PendingWriteActionType.LOG_WEIGHT -> {
                val w = json.optDouble("weightKg", Double.NaN)
                val label = if (!w.isNaN()) String.format(java.util.Locale.US, "%.1f kg", w) else "Body Metric"
                "Log Weight ($label)" to "Biometric entry for ${json.optString("dateKey").ifBlank { "today" }}"
            }
            PendingWriteActionType.SAVE_ROUTINE -> {
                val name = json.optString("name", "Custom Routine")
                val count = json.optJSONArray("exercises")?.length() ?: 0
                "Save Routine: $name" to "$count exercises (${json.optString("splitTag", "Custom")})"
            }
            PendingWriteActionType.APPLY_WEEKLY_SPLIT -> {
                val days = json.optJSONArray("days")?.length() ?: 0
                "Apply Weekly Split" to "$days scheduled days & saved routines"
            }
        }

        fun buildMcpClientConfigSnippet(
            endpointUrl: String,
            bearerToken: String,
            serverKey: String = "rynpace",
            includeSecretToken: Boolean = false
        ): String {
            val safeToken = if (includeSecretToken && bearerToken.isNotBlank()) {
                bearerToken
            } else {
                app.rynpace.github.data.platform.SecureClipboardHelper.REDACTED_TOKEN_PLACEHOLDER
            }
            val safeKey = DomainHandleValidator.sanitizeHandle(serverKey).ifBlank { "rynpace" }
            return JSONObject().put(
                "mcpServers",
                JSONObject().put(
                    safeKey,
                    JSONObject()
                        .put("type", "http")
                        .put("url", endpointUrl)
                        .put("headers", JSONObject().put("Authorization", "Bearer $safeToken"))
                )
            ).toString(2).replace("\\/", "/")
        }

        fun buildCurlQuickStartSnippet(
            restBaseUrl: String,
            bearerToken: String,
            includeSecretToken: Boolean = false
        ): String {
            val safeToken = if (includeSecretToken && bearerToken.isNotBlank()) {
                bearerToken
            } else {
                app.rynpace.github.data.platform.SecureClipboardHelper.REDACTED_TOKEN_PLACEHOLDER
            }
            return "curl -H \"Authorization: Bearer $safeToken\" \"$restBaseUrl/summary/today\""
        }
    }
}
