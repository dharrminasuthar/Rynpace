package app.rynpace.github.data.ai

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

enum class TunnelConnectionStatus(val label: String) {
    IDLE("Local Only"),
    CONNECTING("Connecting Tunnel..."),
    CONNECTED("Live on Internet"),
    RECONNECTING("Reconnecting..."),
    SUBDOMAIN_TAKEN("Handle In Use"),
    GATEWAY_UNREACHABLE("Relay Unreachable"),
    ERROR("Tunnel Error")
}

data class TunnelStateSnapshot(
    val status: TunnelConnectionStatus = TunnelConnectionStatus.IDLE,
    val detail: String = "Stateless outbound tunnel stopped",
    val latencyMs: Long? = null,
    val proxiedRequests: Int = 0,
    val suggestedAlternateHandle: String? = null
)

data class BridgeIncomingRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: String,
    val transportSource: String = "HTTP"
)

data class BridgeHttpResponse(
    val statusCode: Int,
    val statusText: String,
    val body: String,
    val contentType: String = "application/json; charset=utf-8",
    val headers: Map<String, String> = emptyMap()
)

/**
 * Stateless outbound WSS reverse-tunnel client.
 *
 * Architecture:
 * - Zero cloud database storage: all fitness logs, workouts, and secrets stay 100% on-device.
 * - The phone dials outbound over TLS (wss://) to a stateless edge router for `<user>.coremetric.io`.
 * - Registration sends only the chosen subdomain and a SHA-256 fingerprint of the Bearer token.
 * - Incoming HTTPS requests to `https://<user>.coremetric.io/mcp` or `/api/v1/...` are streamed
 *   down the WebSocket, authenticated and executed on-device by LocalMcpRestBridgeServer, and
 *   streamed straight back to the internet caller without touching any cloud database.
 */
class CoreMetricCloudTunnelClient(
    private val requestDispatcher: suspend (BridgeIncomingRequest) -> BridgeHttpResponse,
    private val onAudit: (protocol: String, action: String, outcome: String) -> Unit,
    private val registrationTimeoutMs: Long = DEFAULT_REGISTRATION_TIMEOUT_MS,
    private val webSocketFactory: ((Request, WebSocketListener) -> WebSocket)? = null,
    private val requestDispatchTimeoutMs: Long = BridgeResourceBudgets.REQUEST_DISPATCH_TIMEOUT_MS,
    baseHttpClient: OkHttpClient? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeRequestJobs = ConcurrentHashMap.newKeySet<Job>()
    private val inboundRequestSemaphore = java.util.concurrent.Semaphore(BridgeResourceBudgets.MAX_CONCURRENT_CONNECTIONS)
    private val ownsHttpClient: Boolean = baseHttpClient == null
    internal val client: OkHttpClient = (baseHttpClient?.newBuilder() ?: OkHttpClient.Builder())
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val _state = MutableStateFlow(TunnelStateSnapshot())
    val state: StateFlow<TunnelStateSnapshot> = _state.asStateFlow()

    @Volatile
    private var activeSocket: WebSocket? = null
    @Volatile
    private var activeConfig: LocalBridgeConfig? = null
    @Volatile
    private var manuallyStopped: Boolean = true
    private var reconnectJob: Job? = null
    private var registrationTimeoutJob: Job? = null
    private val registeredForSocket = java.util.concurrent.atomic.AtomicBoolean(false)
    private val reconnectAttempts = AtomicInteger(0)
    private val proxiedCounter = AtomicInteger(0)
    private var connectStartMs: Long = 0L

    @Synchronized
    fun connect(config: LocalBridgeConfig) {
        val handleResult = DomainHandleValidator.validateHandle(config.usernameHandle)
        val domainResult = DomainHandleValidator.validateBaseDomain(config.baseDomain)
        val relayResult = DomainHandleValidator.validateRelayGatewayUrl(config.relayGatewayUrl)

        if (handleResult.isFailure || domainResult.isFailure || relayResult.isFailure) {
            val err = handleResult.exceptionOrNull()?.localizedMessage
                ?: domainResult.exceptionOrNull()?.localizedMessage
                ?: relayResult.exceptionOrNull()?.localizedMessage
                ?: "Invalid dynamic domain or relay URL."
            disconnectInternal(
                TunnelStateSnapshot(
                    status = TunnelConnectionStatus.ERROR,
                    detail = err,
                    proxiedRequests = proxiedCounter.get()
                )
            )
            return
        }

        val normalizedHandle = handleResult.getOrThrow()
        val normalizedDomain = "$normalizedHandle.${domainResult.getOrThrow()}"
        val relayBaseUrl = relayResult.getOrThrow()

        disconnectInternal(keepReconnectReset = true)
        manuallyStopped = false
        activeConfig = config
        reconnectAttempts.set(0)
        openSocket(config, normalizedHandle, normalizedDomain, relayBaseUrl)
    }

    @Synchronized
    fun disconnect() {
        manuallyStopped = true
        activeConfig = null
        disconnectInternal(
            TunnelStateSnapshot(
                status = TunnelConnectionStatus.IDLE,
                detail = "Stateless outbound tunnel stopped",
                proxiedRequests = proxiedCounter.get()
            )
        )
    }

    @Synchronized
    fun shutdown() {
        disconnect()
        scope.cancel()
        if (ownsHttpClient) {
            runCatching { client.dispatcher.executorService.shutdown() }
            runCatching { client.connectionPool.evictAll() }
        }
    }

    private fun disconnectInternal(
        nextState: TunnelStateSnapshot? = null,
        keepReconnectReset: Boolean = false
    ) {
        reconnectJob?.cancel()
        reconnectJob = null
        registrationTimeoutJob?.cancel()
        registrationTimeoutJob = null
        activeRequestJobs.forEach { it.cancel() }
        activeRequestJobs.clear()
        registeredForSocket.set(false)
        val sock = activeSocket
        activeSocket = null
        runCatching { sock?.close(1000, "Bridge stopped") }
        if (!keepReconnectReset) {
            reconnectAttempts.set(0)
        }
        if (nextState != null) {
            _state.value = nextState
        }
    }

    private fun openSocket(
        config: LocalBridgeConfig,
        handle: String,
        fullDomain: String,
        relayBaseUrl: String
    ) {
        val separator = if (relayBaseUrl.contains("?")) "&" else "?"
        val encodedSub = URLEncoder.encode(handle, "UTF-8")
        val encodedDomain = URLEncoder.encode(fullDomain, "UTF-8")
        val wsUrl = "$relayBaseUrl${separator}subdomain=$encodedSub&domain=$encodedDomain&protocol=coremetric-tunnel-v1"

        registrationTimeoutJob?.cancel()
        registrationTimeoutJob = null
        registeredForSocket.set(false)

        connectStartMs = System.currentTimeMillis()
        _state.update {
            it.copy(
                status = if (reconnectAttempts.get() == 0) TunnelConnectionStatus.CONNECTING else TunnelConnectionStatus.RECONNECTING,
                detail = "Opening stateless WSS tunnel for $fullDomain...",
                suggestedAlternateHandle = null
            )
        }

        val requestBuilder = Request.Builder()
            .url(wsUrl)
            .header("X-CoreMetric-Subdomain", handle)
            .header("X-CoreMetric-Domain", fullDomain)
            .header("X-CoreMetric-Storage", "on-device-only")
        if (config.relayRegistrationSecret.isNotBlank()) {
            requestBuilder.header("X-Relay-Device-Secret", config.relayRegistrationSecret.trim())
        }
        val request = requestBuilder.build()

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                synchronized(this@CoreMetricCloudTunnelClient) {
                    if (activeSocket !== webSocket || manuallyStopped) return
                    val rtt = (System.currentTimeMillis() - connectStartMs).coerceAtLeast(1L)
                    val handshake = buildRegistrationPayload(
                        handle = handle,
                        fullDomain = fullDomain,
                        bearerToken = config.bearerToken
                    )
                    webSocket.send(handshake)
                    // Wait for explicit tunnel_registered ack within a bounded timeout before showing Live/Connected
                    _state.update {
                        it.copy(
                            status = TunnelConnectionStatus.CONNECTING,
                            detail = "Registering $fullDomain with edge router...",
                            latencyMs = rtt,
                            proxiedRequests = proxiedCounter.get()
                        )
                    }
                    reconnectAttempts.set(0)
                    onAudit("TUNNEL", "WSS opened ($fullDomain)", "Handshaking (${rtt}ms RTT)")

                    val timeoutMs = registrationTimeoutMs.coerceAtLeast(50L)
                    registrationTimeoutJob?.cancel()
                    registrationTimeoutJob = scope.launch {
                        delay(timeoutMs)
                        synchronized(this@CoreMetricCloudTunnelClient) {
                            if (activeSocket === webSocket && !manuallyStopped && !registeredForSocket.get()) {
                                activeSocket = null
                                runCatching { webSocket.close(CLOSE_CODE_REGISTRATION_TIMEOUT, "Registration timeout") }
                                val timeoutSecLabel = if (timeoutMs >= 1000L) "${timeoutMs / 1000}s" else "${timeoutMs}ms"
                                _state.value = TunnelStateSnapshot(
                                    status = TunnelConnectionStatus.ERROR,
                                    detail = "Relay did not acknowledge tunnel_registered within $timeoutSecLabel for $fullDomain. Update your relay to handle tunnel_register or tap Retry.",
                                    proxiedRequests = proxiedCounter.get()
                                )
                                onAudit("TUNNEL", "Registration timeout ($fullDomain)", "No tunnel_registered ack")
                            }
                        }
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (activeSocket !== webSocket || manuallyStopped) return
                if (text.toByteArray(Charsets.UTF_8).size > BridgeResourceBudgets.MAX_TUNNEL_FRAME_BYTES) {
                    onAudit("TUNNEL", "Dropped oversized relay frame ($fullDomain)", "Exceeded ${BridgeResourceBudgets.MAX_TUNNEL_FRAME_BYTES} bytes")
                    return
                }
                // Resolve handshake frames on the socket callback. An IO worker may be
                // queued past the deadline even when the acknowledgement arrived in time.
                val frame = runCatching { JSONObject(text) }.getOrNull() ?: return
                synchronized(this@CoreMetricCloudTunnelClient) {
                    if (activeSocket !== webSocket || manuallyStopped) return
                    when (frame.optString("type").lowercase()) {
                        "tunnel_registered" -> {
                            registrationTimeoutJob?.cancel()
                            registrationTimeoutJob = null
                            if (!registeredForSocket.compareAndSet(false, true)) {
                                return // Ignore duplicate acks on the same socket
                            }
                            val rtt = (System.currentTimeMillis() - connectStartMs).coerceAtLeast(1L)
                            _state.update {
                                it.copy(
                                    status = TunnelConnectionStatus.CONNECTED,
                                    detail = "Live at https://$fullDomain • Zero cloud DB",
                                    latencyMs = rtt,
                                    suggestedAlternateHandle = null
                                )
                            }
                            onAudit("TUNNEL", "WSS registered ($fullDomain)", "Live (${rtt}ms RTT)")
                        }
                        "subdomain_taken", "conflict" -> {
                            registrationTimeoutJob?.cancel()
                            registrationTimeoutJob = null
                            registeredForSocket.set(false)
                            val suggested = frame.optString("suggestedHandle")
                                .ifBlank { DomainHandleValidator.suggestAlternateHandle(handle) }
                            manuallyStopped = true
                            _state.value = TunnelStateSnapshot(
                                status = TunnelConnectionStatus.SUBDOMAIN_TAKEN,
                                detail = frame.optString("message").ifBlank { "$fullDomain is currently active on another phone." },
                                proxiedRequests = proxiedCounter.get(),
                                suggestedAlternateHandle = suggested
                            )
                            onAudit("TUNNEL", "Handle collision ($fullDomain)", "Suggested: $suggested")
                            runCatching { webSocket.close(1000, "Conflict") }
                        }
                        "ping", "http_request" -> scope.launchTrackedBridgeRequest(activeRequestJobs) {
                            handleInboundFrame(webSocket, frame, fullDomain)
                        }
                        else -> Unit
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                synchronized(this@CoreMetricCloudTunnelClient) {
                    if (activeSocket !== webSocket || manuallyStopped) return
                    activeSocket = null
                    registrationTimeoutJob?.cancel()
                    registrationTimeoutJob = null
                    registeredForSocket.set(false)
                    if (code == 4009 || reason.contains("subdomain_taken", ignoreCase = true)) {
                        val suggestion = DomainHandleValidator.suggestAlternateHandle(handle)
                        _state.value = TunnelStateSnapshot(
                            status = TunnelConnectionStatus.SUBDOMAIN_TAKEN,
                            detail = "$fullDomain is currently active on another device. Try $suggestion.",
                            proxiedRequests = proxiedCounter.get(),
                            suggestedAlternateHandle = suggestion
                        )
                        onAudit("TUNNEL", "Handle collision ($fullDomain)", "409 Subdomain in use")
                        return
                    }
                    scheduleReconnect(config, handle, fullDomain, relayBaseUrl, reason.ifBlank { "Tunnel closed ($code)" })
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                synchronized(this@CoreMetricCloudTunnelClient) {
                    if (activeSocket !== webSocket || manuallyStopped) return
                    activeSocket = null
                    registrationTimeoutJob?.cancel()
                    registrationTimeoutJob = null
                    registeredForSocket.set(false)
                    val httpCode = response?.code
                    if (httpCode == 409) {
                        val suggestion = DomainHandleValidator.suggestAlternateHandle(handle)
                        _state.value = TunnelStateSnapshot(
                            status = TunnelConnectionStatus.SUBDOMAIN_TAKEN,
                            detail = "$fullDomain is currently claimed by another live session. Try $suggestion.",
                            proxiedRequests = proxiedCounter.get(),
                            suggestedAlternateHandle = suggestion
                        )
                        onAudit("TUNNEL", "Handle collision ($fullDomain)", "409 Conflict")
                        return
                    }
                    val errMsg = t.localizedMessage ?: response?.message ?: "Edge relay unreachable"
                    scheduleReconnect(config, handle, fullDomain, relayBaseUrl, errMsg)
                }
            }
        }

        activeSocket = webSocketFactory?.invoke(request, listener)
            ?: client.newWebSocket(request, listener)
    }

    private suspend fun handleInboundFrame(
        webSocket: WebSocket,
        frame: JSONObject,
        fullDomain: String
    ) {
        if (activeSocket !== webSocket || manuallyStopped) return
        when (frame.optString("type").lowercase()) {
            "ping" -> {
                webSocket.send(
                    JSONObject()
                        .put("type", "pong")
                        .put("ts", System.currentTimeMillis())
                        .toString()
                )
            }
            "http_request" -> {
                val reqId = frame.optString("requestId")
                if (reqId.isBlank()) return
                if (!inboundRequestSemaphore.tryAcquire()) {
                    val busyResp = BridgeHttpResponse(
                        statusCode = 503,
                        statusText = "Service Unavailable",
                        body = JSONObject().put("error", "Bridge is busy handling concurrent requests.").toString()
                    )
                    webSocket.send(buildHttpResponseFrame(reqId, busyResp).toString())
                    return
                }
                try {
                    val method = frame.optString("method", "GET").uppercase()
                    val path = frame.optString("path", "/api/v1/health")
                    val body = frame.optString("body", "")
                    val headersObj = frame.optJSONObject("headers") ?: JSONObject()
                    val headers = mutableMapOf<String, String>()
                    val keys = headersObj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val cleanKey = key.lowercase().replace("\r", "").replace("\n", "")
                        val cleanVal = headersObj.optString(key).replace("\r", "").replace("\n", "")
                        if (cleanKey.isNotBlank()) headers[cleanKey] = cleanVal
                    }
                    // Always pin x-forwarded-host to the verified tunnel domain; never trust caller-supplied values (#258).
                    headers["x-forwarded-host"] = fullDomain

                    val resp = if (body.toByteArray(Charsets.UTF_8).size > BridgeResourceBudgets.MAX_BODY_BYTES) {
                        BridgeHttpResponse(
                            statusCode = 413,
                            statusText = "Payload Too Large",
                            body = JSONObject().put("error", "Request body exceeded size limit.").toString()
                        )
                    } else {
                        try {
                            withTimeout(requestDispatchTimeoutMs.coerceAtLeast(100L)) {
                                requestDispatcher(
                                    BridgeIncomingRequest(
                                        method = method,
                                        path = path,
                                        headers = headers,
                                        body = body,
                                        transportSource = "TUNNEL ($fullDomain)"
                                    )
                                )
                            }
                        } catch (ce: TimeoutCancellationException) {
                            BridgeHttpResponse(
                                statusCode = 504,
                                statusText = "Gateway Timeout",
                                body = JSONObject().put("error", "Bridge request timed out.").toString()
                            )
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            BridgeHttpResponse(
                                statusCode = 500,
                                statusText = "Internal Server Error",
                                body = JSONObject().put("error", "Internal bridge error.").toString()
                            )
                        }
                    }
                    val count = proxiedCounter.incrementAndGet()
                    _state.update { it.copy(proxiedRequests = count) }

                    val outFrame = buildHttpResponseFrame(reqId, resp)
                    webSocket.send(outFrame.toString())
                } finally {
                    inboundRequestSemaphore.release()
                }
            }
        }
    }

    private fun scheduleReconnect(
        config: LocalBridgeConfig,
        handle: String,
        fullDomain: String,
        relayBaseUrl: String,
        reason: String
    ) {
        val attempt = reconnectAttempts.incrementAndGet()
        if (attempt > MAX_RECONNECT_ATTEMPTS) {
            _state.value = TunnelStateSnapshot(
                status = TunnelConnectionStatus.GATEWAY_UNREACHABLE,
                detail = "Edge relay not reachable yet ($reason). Local phone bridge still active on port ${config.port}; deploy/point a stateless relay or tap Retry.",
                proxiedRequests = proxiedCounter.get()
            )
            onAudit("TUNNEL", "Relay unreachable ($fullDomain)", "Local bridge remains active")
            return
        }
        val backoffMs = (2_000L shl (attempt - 1).coerceAtMost(4)).coerceAtMost(30_000L)
        _state.update {
            it.copy(
                status = TunnelConnectionStatus.RECONNECTING,
                detail = "Retry $attempt/$MAX_RECONNECT_ATTEMPTS in ${backoffMs / 1000}s ($reason)"
            )
        }
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(backoffMs)
            synchronized(this@CoreMetricCloudTunnelClient) {
                if (!manuallyStopped && activeConfig == config && activeSocket == null) {
                    openSocket(config, handle, fullDomain, relayBaseUrl)
                }
            }
        }
    }

    companion object {
        private const val MAX_RECONNECT_ATTEMPTS = 4
        const val DEFAULT_REGISTRATION_TIMEOUT_MS = 10_000L
        private const val CLOSE_CODE_REGISTRATION_TIMEOUT = 4008

        fun isNullBodyStatus(statusCode: Int): Boolean =
            statusCode == 204 || statusCode == 205 || statusCode == 304 || (statusCode in 100..199)

        fun buildHttpResponseFrame(requestId: String, resp: BridgeHttpResponse): JSONObject {
            val noBody = isNullBodyStatus(resp.statusCode)
            val outFrame = JSONObject()
                .put("type", "http_response")
                .put("requestId", requestId)
                .put("statusCode", resp.statusCode)
                .put("statusText", resp.statusText)
            if (!noBody) {
                outFrame.put("contentType", resp.contentType)
                outFrame.put("body", resp.body)
            }
            val filteredHeaders = if (noBody) {
                resp.headers.filterKeys { k ->
                    !k.equals("content-type", ignoreCase = true) &&
                        !k.equals("content-length", ignoreCase = true)
                }
            } else {
                resp.headers
            }
            if (filteredHeaders.isNotEmpty()) {
                val respHeaders = JSONObject()
                filteredHeaders.forEach { (k, v) -> respHeaders.put(k, v) }
                outFrame.put("headers", respHeaders)
            }
            return outFrame
        }

        fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun buildRegistrationPayload(
            handle: String,
            fullDomain: String,
            bearerToken: String
        ): String {
            return JSONObject()
                .put("type", "tunnel_register")
                .put("protocol", "coremetric-tunnel-v1")
                .put("subdomain", handle)
                .put("domain", fullDomain)
                .put("storageMode", "on_device_only")
                .put("tokenFingerprint", sha256Hex(bearerToken))
                .toString()
        }

        /**
         * Zero-database stateless Cloudflare Worker + Durable Object reference router.
         * Routes `https://<username>.<baseDomain>/mcp` & `/api/v1/...` directly into the
         * user's phone's outbound WSS tunnel in memory — zero DB writes, zero stored PII.
         */
        fun buildStatelessEdgeWorkerReferenceScript(baseDomain: String): String {
            val cleanBase = DomainHandleValidator.normalizeBaseDomain(baseDomain)
            return """
                |// Rynpace Zero-DB Stateless Edge Tunnel Router (*.$cleanBase)
                |// Deploy on Cloudflare Workers with Durable Object binding `TUNNELS` and secret `RELAY_REGISTRATION_SECRET`
                |// Wildcard DNS route: *.$cleanBase/* -> this Worker (NO database needed!)
                |async function sha256Hex(value) {
                |  const bytes = new TextEncoder().encode(value);
                |  const digest = await crypto.subtle.digest("SHA-256", bytes);
                |  return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, "0")).join("");
                |}
                |function timingSafeEqualHex(a, b) {
                |  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
                |  let diff = 0;
                |  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
                |  return diff === 0;
                |}
                |export default {
                |  async fetch(request, env) {
                |    const url = new URL(request.url);
                |    const host = url.hostname.toLowerCase();
                |    // 1) Phone opens authenticated outbound WSS tunnel: wss://relay.$cleanBase/v1/tunnel/connect?subdomain=frank
                |    if (host === "relay.$cleanBase" && url.pathname === "/v1/tunnel/connect") {
                |      const expectedSecret = String(env.RELAY_REGISTRATION_SECRET || "").trim();
                |      const providedSecret = (request.headers.get("X-Relay-Device-Secret") || request.headers.get("CF-Access-Client-Secret") || "").trim();
                |      if (!expectedSecret || !timingSafeEqualHex(await sha256Hex(providedSecret), await sha256Hex(expectedSecret))) {
                |        return new Response("Unauthorized relay registration", { status: 401 });
                |      }
                |      const sub = (url.searchParams.get("subdomain") || "").toLowerCase();
                |      if (!/^[a-z0-9](?:[a-z0-9-]{1,30}[a-z0-9])$/.test(sub)) return new Response("Invalid subdomain", { status: 400 });
                |      const stub = env.TUNNELS.get(env.TUNNELS.idFromName(sub));
                |      return stub.fetch(request);
                |    }
                |    // 2) External AI agent hits https://<user>.$cleanBase/mcp or /api/v1/*
                |    const suffix = ".$cleanBase";
                |    if (!host.endsWith(suffix)) return new Response("Unknown host", { status: 404 });
                |    const sub = host.slice(0, -suffix.length);
                |    const stub = env.TUNNELS.get(env.TUNNELS.idFromName(sub));
                |    return stub.fetch(request);
                |  }
                |};
                |
                |export class PhoneTunnelDO {
                |  constructor() {
                |    this.phoneSocket = null;
                |    this.registered = false;
                |    this.tokenFingerprint = null;
                |    this.pending = new Map();
                |  }
                |  async fetch(request) {
                |    if ((request.headers.get("Upgrade") || "").toLowerCase() === "websocket") {
                |      if (this.phoneSocket) return new Response("subdomain_taken", { status: 409 });
                |      const [client, server] = Object.values(new WebSocketPair());
                |      server.accept();
                |      this.phoneSocket = server;
                |      this.registered = false;
                |      server.addEventListener("message", (evt) => {
                |        let msg;
                |        try { msg = JSON.parse(evt.data); } catch { return; }
                |        if (msg.type === "tunnel_register") {
                |          if (!/^[a-f0-9]{64}$/i.test(String(msg.tokenFingerprint || ""))) {
                |            server.close(4001, "Missing token fingerprint");
                |            return;
                |          }
                |          this.tokenFingerprint = String(msg.tokenFingerprint).toLowerCase();
                |          this.registered = true;
                |          server.send(JSON.stringify({
                |            type: "tunnel_registered",
                |            protocol: "coremetric-tunnel-v1",
                |            subdomain: msg.subdomain || "",
                |            domain: msg.domain || "",
                |            ts: Date.now()
                |          }));
                |          return;
                |        }
                |        if (msg.type === "ping") {
                |          server.send(JSON.stringify({ type: "pong", ts: Date.now() }));
                |          return;
                |        }
                |        if (msg.type === "http_response" && this.pending.has(msg.requestId)) {
                |          this.pending.get(msg.requestId)(msg);
                |          this.pending.delete(msg.requestId);
                |        }
                |      });
                |      const cleanup = () => {
                |        this.phoneSocket = null;
                |        this.registered = false;
                |        this.tokenFingerprint = null;
                |        for (const [id, resolver] of this.pending.entries()) {
                |          this.pending.delete(id);
                |          resolver({ statusCode: 503, contentType: "application/json; charset=utf-8", body: JSON.stringify({ error: "Phone disconnected" }) });
                |        }
                |      };
                |      server.addEventListener("close", cleanup);
                |      server.addEventListener("error", cleanup);
                |      return new Response(null, { status: 101, webSocket: client });
                |    }
                |    if (!this.phoneSocket || !this.registered || !this.tokenFingerprint) {
                |      return new Response(JSON.stringify({ error: "Phone offline" }), { status: 503, headers: { "Content-Type": "application/json; charset=utf-8" } });
                |    }
                |    const url = new URL(request.url);
                |    const isPublicHealth = request.method === "GET" && url.pathname === "/api/v1/health";
                |    if (!isPublicHealth && request.method !== "OPTIONS") {
                |      const auth = request.headers.get("Authorization") || "";
                |      const token = auth.startsWith("Bearer ") ? auth.slice(7).trim() : "";
                |      if (token.length < 16 || !timingSafeEqualHex(await sha256Hex(token), this.tokenFingerprint)) {
                |        return new Response(JSON.stringify({ error: "Missing or invalid Bearer token." }), { status: 401, headers: { "Content-Type": "application/json; charset=utf-8" } });
                |      }
                |    }
                |    const MAX_PENDING_REQUESTS = 16;
                |    if (this.pending.size >= MAX_PENDING_REQUESTS) {
                |      return new Response(JSON.stringify({ error: "Too many in-flight requests." }), { status: 503, headers: { "Content-Type": "application/json; charset=utf-8" } });
                |    }
                |    const MAX_BODY_BYTES = 262144;
                |    const declaredLen = Number(request.headers.get("Content-Length") || "0");
                |    if (Number.isFinite(declaredLen) && declaredLen > MAX_BODY_BYTES) {
                |      return new Response(JSON.stringify({ error: "Request body exceeded size limit." }), { status: 413, headers: { "Content-Type": "application/json; charset=utf-8" } });
                |    }
                |    const reqId = crypto.randomUUID();
                |    const body = request.method === "GET" || request.method === "HEAD" || request.method === "OPTIONS" ? "" : await request.text();
                |    if (new TextEncoder().encode(body).length > MAX_BODY_BYTES) {
                |      return new Response(JSON.stringify({ error: "Request body exceeded size limit." }), { status: 413, headers: { "Content-Type": "application/json; charset=utf-8" } });
                |    }
                |    const headers = Object.fromEntries(request.headers.entries());
                |    const reply = await new Promise((resolve, reject) => {
                |      const t = setTimeout(() => { this.pending.delete(reqId); reject(new Error("Timeout")); }, 15000);
                |      this.pending.set(reqId, (msg) => { clearTimeout(t); resolve(msg); });
                |      this.phoneSocket.send(JSON.stringify({ type: "http_request", requestId: reqId, method: request.method, path: url.pathname + url.search, headers, body }));
                |    });
                |    const status = Number(reply.statusCode) || 200;
                |    const isNullBody = status === 204 || status === 205 || status === 304 || (status >= 100 && status < 200);
                |    const respHeaders = new Headers(reply.headers || {});
                |    if (isNullBody) {
                |      respHeaders.delete("Content-Type");
                |      respHeaders.delete("Content-Length");
                |      return new Response(null, { status, headers: respHeaders });
                |    }
                |    if (!respHeaders.has("Content-Type")) {
                |      respHeaders.set("Content-Type", reply.contentType || "application/json; charset=utf-8");
                |    }
                |    return new Response(reply.body ?? "", { status, headers: respHeaders });
                |  }
                |}
            """.trimMargin()
        }
    }
}

/** Track the job before even an immediately completing handler can run. */
internal fun CoroutineScope.launchTrackedBridgeRequest(
    active: MutableSet<Job>,
    onFinished: () -> Unit = {},
    handle: suspend () -> Unit
): Job {
    val job = launch(start = CoroutineStart.LAZY) { handle() }
    active.add(job)
    // Also runs when a cancelled parent prevents the coroutine body from starting.
    job.invokeOnCompletion {
        active.remove(job)
        onFinished()
    }
    job.start()
    return job
}
