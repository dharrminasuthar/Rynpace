package app.rynpace.github.data.network

import app.rynpace.github.BuildConfig
import app.rynpace.github.data.ai.AiUrlValidator
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Centralized outbound transport and redirect policy for all CoreMetric network integrations (#167, #258):
 * - Remote AI providers (Gemini, OpenAI, Anthropic), remote MCP servers, and Open Food Facts
 *   require HTTPS strictly (cleartext HTTP is blocked before any network call).
 * - Local AI / local MCP servers allow cleartext HTTP ONLY for the exact loopback hosts
 *   permitted by Android's packaged `res/xml/network_security_config.xml` (`localhost`,
 *   `127.0.0.1`, plus `10.0.2.2` in debug builds) when explicitly opted in.
 * - Authenticated requests disable automatic redirects and apply resolved-IP DNS filtering
 *   to mitigate DNS rebinding and alternate IP-encoding SSRF attacks.
 * - Read-only public requests (Open Food Facts) only allow bounded same-host/allowlisted HTTPS
 *   redirects, blocking protocol downgrades and off-domain redirects.
 */
object IntegrationTransportPolicy {

    enum class EndpointKind {
        REMOTE_AI_PROVIDER,
        LOCAL_AI_PROVIDER,
        EXTERNAL_MCP_SERVER,
        OPEN_FOOD_FACTS,
        CLOUD_RELAY_WSS
    }

    private val BLOCKED_METADATA_HOSTS = setOf(
        "169.254.169.254",
        "metadata.google.internal",
        "metadata.goog",
        "100.100.100.200",
        "0.0.0.0"
    )

    private val SENSITIVE_AUTH_HEADERS = setOf(
        "authorization",
        "x-api-key",
        "x-goog-api-key",
        "cookie",
        "proxy-authorization"
    )

    const val MAX_SAFE_READ_ONLY_REDIRECTS = 2

    val PACKAGED_CLEARTEXT_HOSTS: Set<String> = if (BuildConfig.DEBUG) {
        setOf("localhost", "127.0.0.1", "10.0.2.2")
    } else {
        setOf("localhost", "127.0.0.1")
    }

    fun isCleartextPermittedByNetworkPolicy(host: String): Boolean {
        val normalized = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        return normalized in PACKAGED_CLEARTEXT_HOSTS
    }

    fun isBlockedMetadataOrLinkLocal(host: String): Boolean {
        val h = host.trim().lowercase().trimEnd('.').removePrefix("[").removeSuffix("]")
        if (h.isBlank() || h in BLOCKED_METADATA_HOSTS) return true
        if (h.startsWith("169.254.") || h.startsWith("fe80:") || h == "::" || h == "0:0:0:0:0:0:0:0") return true
        // Reject IPv6-mapped IPv4 addresses targeting metadata/link-local/unspecified (e.g. ::ffff:169.254.169.254)
        val mapped = h.removePrefix("::ffff:")
        if (mapped != h && (mapped in BLOCKED_METADATA_HOSTS || mapped.startsWith("169.254."))) return true
        // Reject decimal/hex integer IPv4 encodings (e.g., 2852039166 or 0xa9fea9fe)
        if (h.all { it.isDigit() } || (h.startsWith("0x") && h.length > 2 && h.substring(2).all { it in '0'..'9' || it in 'a'..'f' })) {
            return true
        }
        return false
    }

    /**
     * Checks a resolved [InetAddress] against link-local, cloud metadata, multicast,
     * unspecified, and (when [allowLoopbackOrPrivate] is false) loopback/site-local ranges (#258).
     */
    fun isBlockedResolvedAddress(address: InetAddress, allowLoopbackOrPrivate: Boolean = false): Boolean {
        if (address.isAnyLocalAddress || address.isLinkLocalAddress || address.isMulticastAddress) return true
        val raw = address.address
        // Check IPv4 (including IPv4-mapped IPv6 ::ffff:a.b.c.d)
        val ipv4Bytes: ByteArray? = when {
            address is Inet4Address && raw.size == 4 -> raw
            address is Inet6Address && raw.size == 16 &&
                (0 until 10).all { raw[it].toInt() == 0 } &&
                raw[10] == 0xFF.toByte() && raw[11] == 0xFF.toByte() -> raw.copyOfRange(12, 16)
            else -> null
        }
        if (ipv4Bytes != null) {
            val b0 = ipv4Bytes[0].toInt() and 0xFF
            val b1 = ipv4Bytes[1].toInt() and 0xFF
            val b2 = ipv4Bytes[2].toInt() and 0xFF
            val b3 = ipv4Bytes[3].toInt() and 0xFF
            // 0.0.0.0/8, 169.254.0.0/16 (link-local/metadata), 100.100.100.200 (Alibaba metadata)
            if (b0 == 0 || (b0 == 169 && b1 == 254) || (b0 == 100 && b1 == 100 && b2 == 100 && b3 == 200)) return true
            if (!allowLoopbackOrPrivate) {
                val isLoopback = b0 == 127
                val isRfc1918 = b0 == 10 || (b0 == 172 && b1 in 16..31) || (b0 == 192 && b1 == 168)
                val isCgnat = b0 == 100 && b1 in 64..127
                if (isLoopback || isRfc1918 || isCgnat) return true
            }
        } else if (!allowLoopbackOrPrivate) {
            if (address.isLoopbackAddress || address.isSiteLocalAddress) return true
            // Unique local IPv6 fc00::/7
            val firstByte = raw.firstOrNull()?.toInt()?.and(0xFF) ?: 0
            if ((firstByte and 0xFE) == 0xFC) return true
        }
        return false
    }

    /**
     * OkHttp [Dns] implementation that blocks DNS rebinding & alternate-encoding SSRF
     * after system DNS resolution (#258).
     */
    class SafeDns(
        private val allowLoopbackOrPrivate: Boolean = false,
        private val delegate: Dns = Dns.SYSTEM
    ) : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val addresses = delegate.lookup(hostname)
            val safe = addresses.filterNot { isBlockedResolvedAddress(it, allowLoopbackOrPrivate) }
            if (safe.isEmpty()) {
                throw UnknownHostException("Blocked connection to restricted resolved address for host '$hostname'.")
            }
            return safe
        }
    }

    /**
     * Validates untrusted remote food thumbnail URLs (from Open Food Facts or restored backups)
     * so Coil never issues requests to arbitrary tracker hosts, loopback, or local file:// URIs (#258).
     */
    fun sanitizePublicFoodImageUrl(
        rawUrl: String?,
        allowedHostSuffixes: Set<String> = setOf("openfoodfacts.org")
    ): String? {
        val cleaned = rawUrl?.trim().orEmpty()
        if (cleaned.isBlank() || cleaned.length > 2_048) return null
        val uri = runCatching { URI(cleaned) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (!uri.rawUserInfo.isNullOrBlank()) return null
        val host = uri.host?.lowercase()?.trimEnd('.').orEmpty()
        if (host.isBlank() || isBlockedMetadataOrLinkLocal(host)) return null
        val allowed = allowedHostSuffixes.any { suffix ->
            val s = suffix.lowercase().trimStart('.')
            host == s || host.endsWith(".$s")
        }
        return if (allowed) cleaned else null
    }

    fun validateHttpEndpoint(
        rawUrl: String,
        kind: EndpointKind,
        allowLocalCleartext: Boolean = (kind == EndpointKind.LOCAL_AI_PROVIDER)
    ): Result<String> {
        val cleaned = rawUrl.trim().trimEnd('/')
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("Endpoint URL cannot be blank."))
        }
        val uri = runCatching { URI(cleaned) }.getOrNull()
            ?: return Result.failure(
                IllegalArgumentException("Enter a valid URL (for example, https://api.example.com/v1).")
            )
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (scheme != "https" && scheme != "http") {
            return Result.failure(
                IllegalArgumentException("Only https:// endpoints (or local http:// when explicitly enabled) are allowed.")
            )
        }
        if (host.isBlank()) {
            return Result.failure(IllegalArgumentException("URL must include a hostname or IP address."))
        }
        if (!uri.rawUserInfo.isNullOrBlank()) {
            return Result.failure(
                IllegalArgumentException("Embedded credentials in endpoint URLs are not allowed. Use the API key or token field instead.")
            )
        }
        if (isBlockedMetadataOrLinkLocal(host)) {
            return Result.failure(
                IllegalArgumentException("Destination host '$host' is blocked by Rynpace transport policy.")
            )
        }

        if (scheme == "http") {
            val permitsLocalHttp = when (kind) {
                EndpointKind.REMOTE_AI_PROVIDER,
                EndpointKind.OPEN_FOOD_FACTS,
                EndpointKind.CLOUD_RELAY_WSS -> false
                EndpointKind.LOCAL_AI_PROVIDER,
                EndpointKind.EXTERNAL_MCP_SERVER -> allowLocalCleartext && isCleartextPermittedByNetworkPolicy(host)
            }
            if (!permitsLocalHttp) {
                val reason = when (kind) {
                    EndpointKind.REMOTE_AI_PROVIDER ->
                        "Remote AI providers must use https:// to protect your API key and fitness data."
                    EndpointKind.OPEN_FOOD_FACTS ->
                        "Barcode nutrition lookups must use https://."
                    EndpointKind.LOCAL_AI_PROVIDER,
                    EndpointKind.EXTERNAL_MCP_SERVER ->
                        if (allowLocalCleartext && AiUrlValidator.isLoopbackOrPrivateLan(host)) {
                            "Cleartext http:// to '$host' is blocked by Android network security policy. Use https:// for LAN hosts (for example via a local TLS proxy) or a loopback host (http://127.0.0.1, http://localhost, or http://10.0.2.2)."
                        } else {
                            "Public endpoints must use https://. Plain http:// is only allowed for explicitly enabled loopback hosts (localhost, 127.0.0.1, 10.0.2.2)."
                        }
                    EndpointKind.CLOUD_RELAY_WSS ->
                        "Cloud relays must use encrypted wss://."
                }
                return Result.failure(IllegalArgumentException(reason))
            }
        }
        return Result.success(cleaned)
    }

    fun validateWssRelayEndpoint(
        rawUrl: String,
        allowLocalWs: Boolean = false
    ): Result<String> {
        val cleaned = rawUrl.trim().trimEnd('/')
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("Tunnel relay URL cannot be blank."))
        }
        val uri = runCatching { URI(cleaned) }.getOrNull()
            ?: return Result.failure(
                IllegalArgumentException("Enter a valid WebSocket URL (e.g., wss://relay.example.org/v1/tunnel/connect).")
            )
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (scheme != "wss" && scheme != "ws") {
            return Result.failure(
                IllegalArgumentException("Stateless tunnel relay must use wss:// (or local ws:// for loopback testing).")
            )
        }
        if (!uri.rawUserInfo.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Embedded credentials in relay URLs are not allowed."))
        }
        if (host.isBlank() || isBlockedMetadataOrLinkLocal(host)) {
            return Result.failure(IllegalArgumentException("Relay host is invalid or restricted."))
        }
        if (scheme == "ws" && (!allowLocalWs || !isCleartextPermittedByNetworkPolicy(host))) {
            return Result.failure(
                IllegalArgumentException("Tunnel relays must use encrypted wss:// (plain ws:// is only permitted for loopback testing on localhost, 127.0.0.1, or 10.0.2.2).")
            )
        }
        return Result.success(cleaned)
    }

    /**
     * Validates a redirect Location header against strict downgrade and host-boundary rules.
     */
    fun validateRedirectTarget(
        originalUrl: HttpUrl,
        locationHeader: String?,
        allowedHostSuffixes: Set<String> = emptySet(),
        requireSameHostOrAllowedSuffix: Boolean = true
    ): Result<HttpUrl> {
        val rawLocation = locationHeader?.trim().orEmpty()
        if (rawLocation.isBlank()) {
            return Result.failure(IOException("Blocked redirect with empty Location header."))
        }
        val target = originalUrl.resolve(rawLocation)
            ?: rawLocation.toHttpUrlOrNull()
            ?: return Result.failure(IOException("Blocked malformed redirect target."))

        if (target.scheme != "https" && target.scheme != "http") {
            return Result.failure(IOException("Blocked redirect to unsupported scheme '${target.scheme}'."))
        }
        if (originalUrl.isHttps && !target.isHttps) {
            return Result.failure(
                IOException("Blocked insecure HTTPS-to-HTTP redirect from ${originalUrl.host} to ${target.host}.")
            )
        }
        if (target.username.isNotEmpty() || target.password.isNotEmpty()) {
            return Result.failure(IOException("Blocked redirect containing embedded URL credentials."))
        }
        if (isBlockedMetadataOrLinkLocal(target.host)) {
            return Result.failure(IOException("Blocked redirect to restricted host '${target.host}'."))
        }
        if (requireSameHostOrAllowedSuffix) {
            val origHost = originalUrl.host.lowercase()
            val nextHost = target.host.lowercase()
            val sameHost = nextHost == origHost && target.port == originalUrl.port
            val allowedSuffix = allowedHostSuffixes.any { suffix ->
                val cleanSuffix = suffix.lowercase().trimStart('.')
                nextHost == cleanSuffix || nextHost.endsWith(".$cleanSuffix")
            }
            if (!sameHost && !allowedSuffix) {
                return Result.failure(
                    IOException("Blocked cross-host redirect from ${originalUrl.host} to ${target.host}.")
                )
            }
        }
        return Result.success(target)
    }

    /**
     * Hardens an [OkHttpClient] for authenticated private requests (AI providers, External MCP, WSS relay):
     * - Disables all automatic HTTP and SSL redirects.
     * - Blocks any 3xx response immediately with an actionable security error so headers/tokens/body
     *   are never forwarded across origins or downgraded to cleartext.
     */
    fun hardenAuthenticatedClient(baseClient: OkHttpClient): OkHttpClient {
        val alreadyHardened = baseClient.interceptors.any { it is StrictNoRedirectInterceptor }
        val builder = baseClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .dns(SafeDns(allowLoopbackOrPrivate = true))
        if (!alreadyHardened) {
            builder.interceptors().add(0, StrictNoRedirectInterceptor())
        }
        return builder.build()
    }

    /**
     * Hardens an [OkHttpClient] for read-only public API calls (Open Food Facts):
     * - Disables OkHttp's automatic redirects.
     * - Blocks resolved private/loopback/metadata IPs via [SafeDns].
     * - Enforces HTTPS-only same-host / allowlisted-suffix redirects up to [MAX_SAFE_READ_ONLY_REDIRECTS]
     *   hops, stripping any auth headers on host changes and rejecting downgrades or off-domain targets.
     */
    fun hardenReadOnlyPublicClient(
        baseClient: OkHttpClient,
        allowedHostSuffixes: Set<String> = setOf("openfoodfacts.org")
    ): OkHttpClient {
        val alreadyHardened = baseClient.interceptors.any { it is SafeReadOnlyRedirectInterceptor }
        val builder = baseClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .dns(SafeDns(allowLoopbackOrPrivate = false))
        if (!alreadyHardened) {
            builder.interceptors().add(0, SafeReadOnlyRedirectInterceptor(allowedHostSuffixes))
        }
        return builder.build()
    }

    fun newAuthenticatedClient(
        connectTimeoutSec: Long = 20,
        readTimeoutSec: Long = 90,
        writeTimeoutSec: Long = 30,
        baseClient: OkHttpClient? = null
    ): OkHttpClient {
        val builder = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
            .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSec, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
        val alreadyHardened = baseClient?.interceptors?.any { it is StrictNoRedirectInterceptor } == true
        if (!alreadyHardened) {
            builder.addInterceptor(StrictNoRedirectInterceptor())
        }
        return builder.build()
    }

    fun newReadOnlyPublicClient(
        connectTimeoutSec: Long = 10,
        readTimeoutSec: Long = 10,
        allowedHostSuffixes: Set<String> = setOf("openfoodfacts.org")
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(SafeReadOnlyRedirectInterceptor(allowedHostSuffixes))
            .build()
    }

    private fun isRedirectStatus(code: Int): Boolean =
        code == 301 || code == 302 || code == 303 || code == 307 || code == 308

    private class StrictNoRedirectInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val response = chain.proceed(request)
            if (isRedirectStatus(response.code)) {
                val location = response.header("Location")
                response.close()
                val detail = if (!location.isNullOrBlank()) " to '$location'" else ""
                throw IOException(
                    "Blocked unexpected HTTP ${response.code} redirect$detail from ${request.url.host} to protect your credentials and private data. Update the endpoint URL directly."
                )
            }
            return response
        }
    }

    private class SafeReadOnlyRedirectInterceptor(
        private val allowedHostSuffixes: Set<String>
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            var currentRequest = chain.request()
            var response = chain.proceed(currentRequest)
            var hops = 0

            while (isRedirectStatus(response.code)) {
                val method = currentRequest.method.uppercase()
                if (method != "GET" && method != "HEAD") {
                    response.close()
                    throw IOException("Blocked redirect on non-read-only HTTP $method request.")
                }
                if (hops >= MAX_SAFE_READ_ONLY_REDIRECTS) {
                    response.close()
                    throw IOException("Blocked redirect chain exceeding $MAX_SAFE_READ_ONLY_REDIRECTS hops.")
                }
                val location = response.header("Location")
                val validated = validateRedirectTarget(
                    originalUrl = currentRequest.url,
                    locationHeader = location,
                    allowedHostSuffixes = allowedHostSuffixes,
                    requireSameHostOrAllowedSuffix = true
                )
                response.close()
                val nextUrl = validated.getOrElse { err ->
                    throw (err as? IOException ?: IOException(err.message ?: "Blocked unsafe redirect.", err))
                }
                val hostChanged = !nextUrl.host.equals(currentRequest.url.host, ignoreCase = true) ||
                    nextUrl.port != currentRequest.url.port
                val nextReqBuilder = currentRequest.newBuilder().url(nextUrl)
                if (hostChanged) {
                    for (headerName in currentRequest.headers.names()) {
                        if (headerName.lowercase() in SENSITIVE_AUTH_HEADERS) {
                            nextReqBuilder.removeHeader(headerName)
                        }
                    }
                }
                currentRequest = nextReqBuilder.build()
                hops += 1
                response = chain.proceed(currentRequest)
            }
            return response
        }
    }
}
