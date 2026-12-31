package app.rynpace.github.shared.sync

import app.rynpace.github.shared.platform.RynpacePlatformBridge
import app.rynpace.github.shared.store.RynpaceDiaryState
import app.rynpace.github.shared.store.RynpaceDiaryStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class LanSyncEnvelope(
    val version: Int = 1,
    val deviceName: String = "Rynpace Device",
    val exportedAtEpochMs: Long = 0L,
    val diaryState: RynpaceDiaryState,
)

/**
 * Privacy-first local Wi-Fi cross-device sync protocol (Android ↔ iOS).
 * Strictly restricts endpoints to RFC1918 private LAN IPv4 addresses or loopback
 * and authenticates every transfer with a one-time 6-digit pairing PIN.
 */
object SharedLanSyncProtocol {
    const val HEADER_PAIRING_PIN = "X-Rynpace-Pin"
    const val PATH_STATUS = "/api/lan-sync/status"
    const val PATH_EXPORT = "/api/lan-sync/export"
    const val PATH_IMPORT = "/api/lan-sync/import"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun isValidPairingPin(pin: String): Boolean =
        pin.length == 6 && pin.all { it in '0'..'9' }

    fun constantTimeEquals(a: String, b: String): Boolean {
        val aBytes = a.encodeToByteArray()
        val bBytes = b.encodeToByteArray()
        val maxLen = maxOf(aBytes.size, bBytes.size)
        var diff = aBytes.size xor bBytes.size
        for (i in 0 until maxLen) {
            val ab = if (i < aBytes.size) aBytes[i].toInt() else 0
            val bb = if (i < bBytes.size) bBytes[i].toInt() else 0
            diff = diff or (ab xor bb)
        }
        return diff == 0
    }

    fun validateLocalSyncBaseUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter the local Wi-Fi sync URL shown on your other device."))
        }
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
        val schemeEnd = withScheme.indexOf("://")
        if (schemeEnd <= 0) {
            return Result.failure(IllegalArgumentException("Invalid local sync URL."))
        }
        val scheme = withScheme.substring(0, schemeEnd).lowercase()
        val authority = withScheme.substring(schemeEnd + 3).substringBefore("/")
        val host = authority.substringBefore(":").lowercase()
        val portStr = authority.substringAfter(":", "")
        val port = portStr.toIntOrNull()
        if (scheme != "http" && scheme != "https") {
            return Result.failure(IllegalArgumentException("Only http:// or https:// is supported on local Wi-Fi."))
        }
        if (port == null || port !in 1024..65535) {
            return Result.failure(IllegalArgumentException("Include the local sync port (e.g. http://192.168.1.42:8765)."))
        }
        if (!isLoopbackOrPrivateLanHost(host)) {
            return Result.failure(
                IllegalArgumentException("Blocked: Wi-Fi sync only connects to private local network IPs (192.168.x.x, 10.x.x.x, 172.16-31.x.x, or localhost)."),
            )
        }
        return Result.success("$scheme://$host:$port")
    }

    fun isLoopbackOrPrivateLanHost(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h == "localhost" || h == "127.0.0.1") return true
        val parts = h.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        return when {
            octets[0] == 10 -> true
            octets[0] == 192 && octets[1] == 168 -> true
            octets[0] == 172 && octets[1] in 16..31 -> true
            else -> false
        }
    }

    fun encodeEnvelope(state: RynpaceDiaryState, deviceName: String, exportedAtEpochMs: Long = 0L): String =
        json.encodeToString(LanSyncEnvelope(version = 1, deviceName = deviceName, exportedAtEpochMs = exportedAtEpochMs, diaryState = state))

    fun decodeEnvelope(rawJson: String): Result<LanSyncEnvelope> = runCatching {
        val env = json.decodeFromString<LanSyncEnvelope>(rawJson.trim())
        require(env.version == 1) { "Unsupported LAN sync envelope version: ${env.version}" }
        env
    }

    fun pullFromPeer(
        rawBaseUrl: String,
        pin: String,
        bridge: RynpacePlatformBridge,
        store: RynpaceDiaryStore,
        onComplete: (Result<String>) -> Unit,
    ) {
        val cleanPin = pin.trim()
        if (!isValidPairingPin(cleanPin)) {
            onComplete(Result.failure(IllegalArgumentException("Enter the 6-digit pairing PIN shown on the other device.")))
            return
        }
        val baseUrl = validateLocalSyncBaseUrl(rawBaseUrl).getOrElse {
            onComplete(Result.failure(it))
            return
        }
        bridge.performHttpGet(
            url = "$baseUrl$PATH_EXPORT",
            headers = mapOf(HEADER_PAIRING_PIN to cleanPin),
        ) { outcome ->
            if (outcome.errorMessage.isNotBlank()) {
                onComplete(Result.failure(IllegalStateException(outcome.errorMessage)))
                return@performHttpGet
            }
            if (outcome.statusCode == 401 || outcome.statusCode == 403) {
                onComplete(Result.failure(IllegalStateException("Pairing PIN rejected or session locked.")))
                return@performHttpGet
            }
            if (outcome.statusCode !in 200..299) {
                onComplete(Result.failure(IllegalStateException("Peer returned HTTP ${outcome.statusCode}.")))
                return@performHttpGet
            }
            val env = decodeEnvelope(outcome.responseBody).getOrElse {
                onComplete(Result.failure(IllegalStateException("Invalid sync payload: ${it.message}")))
                return@performHttpGet
            }
            val stateJson = json.encodeToString(env.diaryState)
            store.importJsonBackup(stateJson)
                .onSuccess { summary -> onComplete(Result.success("Synced from ${env.deviceName}: $summary")) }
                .onFailure { err -> onComplete(Result.failure(err)) }
        }
    }

    fun pushToPeer(
        rawBaseUrl: String,
        pin: String,
        deviceName: String,
        bridge: RynpacePlatformBridge,
        store: RynpaceDiaryStore,
        onComplete: (Result<String>) -> Unit,
    ) {
        val cleanPin = pin.trim()
        if (!isValidPairingPin(cleanPin)) {
            onComplete(Result.failure(IllegalArgumentException("Enter the 6-digit pairing PIN shown on the other device.")))
            return
        }
        val baseUrl = validateLocalSyncBaseUrl(rawBaseUrl).getOrElse {
            onComplete(Result.failure(it))
            return
        }
        val payload = encodeEnvelope(store.state.value, deviceName = deviceName)
        bridge.performHttpPost(
            url = "$baseUrl$PATH_IMPORT",
            headers = mapOf(HEADER_PAIRING_PIN to cleanPin),
            body = payload,
        ) { outcome ->
            if (outcome.errorMessage.isNotBlank()) {
                onComplete(Result.failure(IllegalStateException(outcome.errorMessage)))
                return@performHttpPost
            }
            if (outcome.statusCode == 401 || outcome.statusCode == 403) {
                onComplete(Result.failure(IllegalStateException("Pairing PIN rejected or session locked.")))
                return@performHttpPost
            }
            if (outcome.statusCode !in 200..299) {
                onComplete(Result.failure(IllegalStateException("Peer returned HTTP ${outcome.statusCode}.")))
                return@performHttpPost
            }
            onComplete(Result.success("Pushed local diary snapshot to peer over Wi-Fi."))
        }
    }
}
