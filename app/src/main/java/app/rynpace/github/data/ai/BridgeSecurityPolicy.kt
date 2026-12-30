package app.rynpace.github.data.ai

import app.rynpace.github.BuildConfig
import java.net.URI

/**
 * Documented resource budgets for the on-device MCP & REST Bridge (#171, #258).
 * Every limit is enforced before allocating buffers or spawning unbounded work.
 */
object BridgeResourceBudgets {
    const val MAX_CONCURRENT_CONNECTIONS = 16
    const val MAX_REQUEST_LINE_BYTES = 4_096
    const val MAX_HEADER_BYTES = 16_384
    const val MAX_HEADER_COUNT = 64
    const val MAX_BODY_BYTES = 262_144 // 256 KiB
    const val SOCKET_READ_TIMEOUT_MS = 10_000
    const val REQUEST_DISPATCH_TIMEOUT_MS = 15_000L
    const val MAX_ACTIVE_MCP_SESSIONS = 128
    const val MAX_MCP_BATCH_SIZE = 16
    const val MAX_TUNNEL_FRAME_BYTES = 524_288 // 512 KiB
    const val MAX_FAILED_AUTH_PER_MINUTE = 20
}

/**
 * Centralized exposure-mode, Origin, and Host header policy shared consistently across
 * both local HTTP sockets and outbound WSS cloud tunnel requests (#169, #258).
 */
object BridgeSecurityPolicy {

    fun isLoopbackHost(host: String): Boolean {
        val h = host.trim().lowercase().removePrefix("[").removeSuffix("]")
        if (h == "localhost" || h == "127.0.0.1" || h == "::1") return true
        return BuildConfig.DEBUG && h == "10.0.2.2"
    }

    /**
     * Enforces Origin allowlisting scoped to the active [LocalBridgeConfig.exposureMode]:
     * - LOOPBACK: loopback origins only (localhost / 127.0.0.1 / ::1; 10.0.2.2 in debug builds).
     * - WIFI_LAN: obsolete persisted mode, never served.
     * - CLOUD_DOMAIN: loopback or exact configured HTTPS publicDomain (never arbitrary LAN origins).
     */
    fun isAllowedOrigin(origin: String, config: LocalBridgeConfig): Boolean {
        val trimmed = origin.trim()
        if (trimmed.isBlank()) return true
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank()) return false

        return when (config.exposureMode) {
            BridgeExposureMode.LOOPBACK -> isLoopbackHost(host)
            BridgeExposureMode.WIFI_LAN -> false
            BridgeExposureMode.CLOUD_DOMAIN -> {
                if (isLoopbackHost(host)) return true
                val configuredDomain = config.publicDomain.trim().lowercase()
                configuredDomain.isNotBlank() && scheme == "https" && host == configuredDomain
            }
        }
    }

    /**
     * Enforces Host / X-Forwarded-Host header policy consistent with the active exposure mode.
     * Only trusts `X-Forwarded-Host` on TUNNEL transport; direct HTTP sockets must pass a valid `Host`.
     * Returns `null` if permitted, or a sanitized error reason if rejected (HTTP 421).
     */
    fun validateHostHeader(
        normalizedHeaders: Map<String, String>,
        config: LocalBridgeConfig,
        transportSource: String
    ): String? {
        val isTunnel = transportSource.startsWith("TUNNEL", ignoreCase = true)
        val isSocket = transportSource.equals("HTTP_SOCKET", ignoreCase = true)
        val rawHeader = when {
            isTunnel -> normalizedHeaders["x-forwarded-host"] ?: normalizedHeaders["host"]
            isSocket -> normalizedHeaders["host"]
            else -> normalizedHeaders["host"] ?: normalizedHeaders["x-forwarded-host"]
        }.orEmpty().trim()
        val host = extractHostName(rawHeader)

        return when (config.exposureMode) {
            BridgeExposureMode.LOOPBACK -> {
                if (isSocket && host.isBlank()) {
                    "Missing Host header in local-only mode."
                } else if (host.isNotBlank() && !isLoopbackHost(host)) {
                    "Host header is not permitted in local-only mode."
                } else null
            }
            BridgeExposureMode.WIFI_LAN -> "Direct Wi-Fi HTTP is disabled."
            BridgeExposureMode.CLOUD_DOMAIN -> {
                val configuredDomain = config.publicDomain.trim().lowercase()
                if (config.enforceHostHeader && configuredDomain.isNotBlank()) {
                    if (host.isBlank()) {
                        return "Missing Host header for active domain."
                    }
                    if (isTunnel) {
                        if (host != configuredDomain) {
                            return "Host does not match active bridge domain."
                        }
                    } else if (host != configuredDomain && !isLoopbackHost(host)) {
                        return "Host does not match active bridge domain."
                    }
                }
                null
            }
        }
    }

    /**
     * Rejects requests arriving via cloud tunnel when the bridge is not explicitly configured
     * for [BridgeExposureMode.CLOUD_DOMAIN].
     */
    fun isTransportPermitted(transportSource: String, config: LocalBridgeConfig): Boolean {
        if (config.bindLan || config.exposureMode == BridgeExposureMode.WIFI_LAN) return false
        if (transportSource.startsWith("TUNNEL", ignoreCase = true)) {
            return config.exposureMode == BridgeExposureMode.CLOUD_DOMAIN
        }
        return true
    }

    internal fun extractHostName(rawHostHeader: String): String {
        if (rawHostHeader.isBlank()) return ""
        val first = rawHostHeader.substringBefore(",").trim().lowercase()
        return if (first.startsWith("[")) {
            first.substringAfter("[").substringBefore("]")
        } else {
            first.substringBefore(":")
        }
    }
}
