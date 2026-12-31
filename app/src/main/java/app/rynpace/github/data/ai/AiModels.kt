package app.rynpace.github.data.ai

import java.net.URI

enum class AiProviderType(
    val displayName: String,
    val shortBadge: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val curatedModels: List<String>,
    val requiresApiKey: Boolean,
    val defaultVision: Boolean,
    val description: String
) {
    GEMINI(
        displayName = "Google Gemini",
        shortBadge = "Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.5-flash",
        curatedModels = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.5-flash-lite"),
        requiresApiKey = true,
        defaultVision = true,
        description = "Fast multimodal cloud models via your Gemini API key"
    ),
    OPENAI(
        displayName = "OpenAI (ChatGPT)",
        shortBadge = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4.1-mini",
        curatedModels = listOf("gpt-4.1-mini", "gpt-4.1", "gpt-5-mini", "gpt-5", "o4-mini", "gpt-4o-mini"),
        requiresApiKey = true,
        defaultVision = true,
        description = "ChatGPT models with native vision and structured JSON"
    ),
    ANTHROPIC(
        displayName = "Anthropic (Claude)",
        shortBadge = "Claude",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultModel = "claude-sonnet-4-6",
        curatedModels = listOf("claude-sonnet-4-6", "claude-haiku-4-5", "claude-opus-4-6", "claude-sonnet-4-20250514"),
        requiresApiKey = true,
        defaultVision = true,
        description = "Claude coaching & vision reasoning via Anthropic API key"
    ),
    OLLAMA(
        displayName = "Ollama (Local)",
        shortBadge = "Ollama",
        defaultBaseUrl = "http://127.0.0.1:11434",
        defaultModel = "llama3.2",
        curatedModels = listOf("llama3.2", "qwen2.5:7b", "gemma3:4b", "llava", "llama3.2-vision"),
        requiresApiKey = false,
        defaultVision = false,
        description = "Downloaded local models via loopback or HTTPS LAN proxy"
    ),
    LM_STUDIO(
        displayName = "LM Studio (Local)",
        shortBadge = "LM Studio",
        defaultBaseUrl = "http://127.0.0.1:1234/v1",
        defaultModel = "local-model",
        curatedModels = listOf("local-model"),
        requiresApiKey = false,
        defaultVision = false,
        description = "Local OpenAI-compatible inference server via loopback or HTTPS proxy"
    ),
    OPENAI_COMPATIBLE(
        displayName = "Custom OpenAI API",
        shortBadge = "Custom",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "openai/gpt-4.1-mini",
        curatedModels = listOf(
            "openai/gpt-4.1-mini",
            "anthropic/claude-sonnet-4.6",
            "google/gemini-2.5-flash",
            "deepseek/deepseek-chat-v3-0324",
            "meta-llama/llama-3.3-70b-instruct"
        ),
        requiresApiKey = true,
        defaultVision = true,
        description = "OpenRouter, Groq, DeepSeek, Together, vLLM, or custom proxy"
    );

    companion object {
        fun fromName(name: String): AiProviderType =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: GEMINI
    }
}

data class AiProviderProfile(
    val id: String,
    val name: String,
    val providerType: AiProviderType,
    val baseUrl: String,
    val modelId: String,
    val apiKey: String = "",
    val supportsVision: Boolean = providerType.defaultVision
) {
    override fun toString(): String =
        "AiProviderProfile(id=$id, name=$name, providerType=$providerType, baseUrl=$baseUrl, modelId=$modelId, apiKey=${if (apiKey.isBlank()) "" else "[REDACTED]"}, supportsVision=$supportsVision)"
}

data class McpToolDefinition(
    val name: String,
    val description: String,
    val inputSchemaJson: String = "{}",
    val serverId: String = "",
    val serverName: String = ""
)

data class ExternalMcpServerConfig(
    val id: String,
    val name: String,
    val endpointUrl: String,
    val authToken: String = "",
    val enabled: Boolean = true,
    val cachedTools: List<McpToolDefinition> = emptyList()
) {
    override fun toString(): String =
        "ExternalMcpServerConfig(id=$id, name=$name, endpointUrl=$endpointUrl, authToken=${if (authToken.isBlank()) "" else "[REDACTED]"}, enabled=$enabled, cachedTools=${cachedTools.size})"
}

enum class BridgeExposureMode(val label: String, val subtitle: String) {
    CLOUD_DOMAIN(
        label = "Internet Domain",
        subtitle = "Self-hosted only. Supply your own domain and secure relay. Your relay handles health data and credentials."
    ),
    WIFI_LAN(
        label = "Wi-Fi LAN",
        subtitle = "Direct Wi-Fi access is unavailable. Use an authenticated secure relay."
    ),
    LOOPBACK(
        label = "This Device",
        subtitle = "Only agents on this phone can connect. Direct Wi-Fi HTTP is disabled."
    );

    companion object {
        fun fromName(name: String?): BridgeExposureMode? =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

data class LocalBridgeConfig(
    val enabled: Boolean = false,
    val bindLan: Boolean = false,
    val port: Int = 8787,
    val bearerToken: String = "",
    val requireApprovalForWrites: Boolean = true,
    val exposureMode: BridgeExposureMode = BridgeExposureMode.LOOPBACK,
    val usernameHandle: String = "",
    val baseDomain: String = DEFAULT_BASE_DOMAIN,
    val relayGatewayUrl: String = DEFAULT_RELAY_GATEWAY_URL,
    val relayRegistrationSecret: String = "",
    val enforceHostHeader: Boolean = true
) {
    override fun toString(): String =
        "LocalBridgeConfig(enabled=$enabled, bindLan=$bindLan, port=$port, bearerToken=${if (bearerToken.isBlank()) "" else "[REDACTED]"}, requireApprovalForWrites=$requireApprovalForWrites, exposureMode=$exposureMode, usernameHandle=$usernameHandle, baseDomain=$baseDomain, relayRegistrationSecret=${if (relayRegistrationSecret.isBlank()) "" else "[REDACTED]"}, enforceHostHeader=$enforceHostHeader)"
    val normalizedHandle: String
        get() = DomainHandleValidator.sanitizeHandle(usernameHandle)

    val normalizedBaseDomain: String
        get() = DomainHandleValidator.normalizeBaseDomain(baseDomain)

    val publicDomain: String
        get() = if (normalizedHandle.isNotBlank() && normalizedBaseDomain.isNotBlank()) "$normalizedHandle.$normalizedBaseDomain" else ""

    val publicMcpUrl: String
        get() = if (publicDomain.isNotBlank()) "https://$publicDomain/mcp" else ""

    val publicRestBaseUrl: String
        get() = if (publicDomain.isNotBlank()) "https://$publicDomain/api/v1" else ""

    val hasRelaySettings: Boolean
        get() = DomainHandleValidator.validateHandle(usernameHandle).isSuccess &&
            DomainHandleValidator.validateBaseDomain(baseDomain).isSuccess &&
            DomainHandleValidator.validateRelayGatewayUrl(relayGatewayUrl).isSuccess &&
            !usesRetiredRelay

    private val usesRetiredRelay: Boolean
        get() = relayGatewayUrl.substringAfter("://", "").substringBefore('/').substringBefore('?')
            .substringBefore(':').trimEnd('.').equals("relay.coremetric.io", ignoreCase = true)

    /** Old wireless settings must never resume a cleartext listener or an inherited relay. */
    internal fun deviceSafe(): LocalBridgeConfig {
        if (bindLan || exposureMode == BridgeExposureMode.WIFI_LAN) {
            return copy(enabled = false, exposureMode = BridgeExposureMode.LOOPBACK, bindLan = false)
                .deviceSafe()
        }
        if (usesRetiredRelay) return copy(
            enabled = enabled && exposureMode == BridgeExposureMode.LOOPBACK,
            baseDomain = baseDomain.takeUnless { normalizedBaseDomain == "coremetric.io" }.orEmpty(),
            relayGatewayUrl = ""
        )
        return if (exposureMode == BridgeExposureMode.CLOUD_DOMAIN && enabled && !hasRelaySettings)
            copy(enabled = false) else this
    }

    companion object {
        const val DEFAULT_BASE_DOMAIN = ""
        const val DEFAULT_RELAY_GATEWAY_URL = ""
    }
}

data class AiVaultState(
    val profiles: List<AiProviderProfile> = emptyList(),
    val activeProfileId: String? = null,
    val externalMcpServers: List<ExternalMcpServerConfig> = emptyList(),
    val bridgeConfig: LocalBridgeConfig = LocalBridgeConfig(),
    val preferredSubscribedApp: SubscribedAiApp = SubscribedAiApp.CHATGPT
) {
    val activeProfile: AiProviderProfile?
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()
}

enum class AiMessageRole {
    SYSTEM, USER, ASSISTANT, TOOL
}

data class AiRequestMessage(
    val role: AiMessageRole,
    val text: String,
    val imageBase64Jpeg: String? = null
)

data class AiCompletionResult(
    val text: String,
    val latencyMs: Long,
    val providerLabel: String
)

data class AiChatMessage(
    val id: String,
    val role: AiMessageRole,
    val content: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val providerLabel: String = "",
    val proposalIds: List<String> = emptyList(),
    val toolCallSummary: String? = null
)

data class AiContextOptions(
    val includeTodaySummary: Boolean = false,
    val includeRecentWorkouts: Boolean = false,
    val includeMuscleRecovery: Boolean = false,
    val includeBiometrics: Boolean = false,
    val includeExternalMcpTools: Boolean = false,
    val includeHistory: Boolean = false,
    val includeDietaryAlerts: Boolean = false,
    val includeFavoriteFoods: Boolean = false

)

data class AiParsedFoodItem(
    val name: String,
    val servingGrams: Double,
    val calories: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
    val fiberG: Double = 0.0,
    val sugarG: Double = 0.0,
    val sodiumMg: Double = 0.0,
    val mealSlot: String = "LUNCH"
)

data class AiParsedWorkoutSet(
    val exerciseName: String,
    val muscleGroup: String,
    val weightKg: Double,
    val reps: Int,
    val setType: String = "NORMAL"
)

data class AiParsedWorkout(
    val title: String,
    val durationMinutes: Int,
    val notes: String,
    val sets: List<AiParsedWorkoutSet>
)

data class AiSplitExerciseItem(
    val name: String,
    val muscleGroup: String,
    val targetSets: Int
)

data class AiGeneratedSplitDay(
    val dayOfWeek: String, // Mon..Sun
    val routineName: String,
    val splitTag: String,
    val isRestDay: Boolean = false,
    val exercises: List<AiSplitExerciseItem> = emptyList()
)

data class AiGeneratedSplit(
    val title: String,
    val rationale: String,
    val days: List<AiGeneratedSplitDay>
)

data class AiGeneratedMealPlan(
    val title: String,
    val summary: String,
    val targetDateKey: String,
    val meals: List<AiParsedFoodItem>,
    val groceryIngredients: List<String> = emptyList()
)

enum class PendingWriteActionType(val label: String) {
    LOG_FOOD("Log Food"),
    LOG_WATER("Log Hydration"),
    LOG_WORKOUT("Log Workout"),
    LOG_WEIGHT("Log Body Weight"),
    SAVE_ROUTINE("Save Routine"),
    APPLY_WEEKLY_SPLIT("Apply Weekly Split"),
    ADD_GROCERY_ITEMS("Update Grocery List"),
    EXTERNAL_MCP_TOOL("External MCP Action")
}

enum class ApprovalStatus(val label: String) {
    PENDING("Pending"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    EXPIRED("Expired"),
    INVALIDATED("Invalidated")
}

data class PendingAgentWrite(
    val id: String,
    val source: String,
    val actionType: PendingWriteActionType,
    val title: String,
    val summary: String,
    val payloadJson: String,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val status: ApprovalStatus = ApprovalStatus.PENDING,
    val destination: String = DEFAULT_LOCAL_DESTINATION,
    val scope: String = "",
    val expiresAtEpochMs: Long = createdAtEpochMs + DEFAULT_APPROVAL_TTL_MS,
    val approvalHash: String = "",
    val executionResult: String? = null
) {
    companion object {
        const val DEFAULT_LOCAL_DESTINATION = "Rynpace (On-Device)"
        const val DEFAULT_APPROVAL_TTL_MS = 15L * 60L * 1000L
    }
}

data class AgentAuditEntry(
    val id: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val protocol: String, // "MCP" or "REST"
    val action: String,
    val outcome: String,
    val isWrite: Boolean = false
)

/**
 * Validates outbound AI and MCP endpoint URLs:
 * - Restricts schemes strictly to http/https
 * - Requires HTTPS for public internet and LAN hosts so user API keys and health data stay encrypted
 * - Permits HTTP strictly for loopback hosts allowed by Android's packaged network security policy
 *   (`localhost`, `127.0.0.1`, `10.0.2.2`) when opted in
 */
object AiUrlValidator {
    fun validateEndpoint(rawUrl: String, allowLocalHttp: Boolean): Result<String> {
        val kind = if (allowLocalHttp) {
            app.rynpace.github.data.network.IntegrationTransportPolicy.EndpointKind.LOCAL_AI_PROVIDER
        } else {
            app.rynpace.github.data.network.IntegrationTransportPolicy.EndpointKind.REMOTE_AI_PROVIDER
        }
        return app.rynpace.github.data.network.IntegrationTransportPolicy.validateHttpEndpoint(
            rawUrl = rawUrl,
            kind = kind,
            allowLocalCleartext = allowLocalHttp
        )
    }

    fun isLoopbackOrPrivateLan(host: String): Boolean {
        val h = host.lowercase().removePrefix("[").removeSuffix("]")
        if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h == "10.0.2.2" || h.endsWith(".local")) {
            return true
        }
        val parts = h.split(".")
        if (parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 }) {
            val a = parts[0].toInt()
            val b = parts[1].toInt()
            if (a == 10) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
            if (a == 127) return true
        }
        return false
    }
}

/**
 * Strict RFC-1123 validator for per-user dynamic MCP & REST subdomains (e.g., frank.coremetric.io)
 * and outbound stateless WSS reverse-tunnel relay endpoints.
 */
object DomainHandleValidator {
    private val HANDLE_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{1,30}[a-z0-9])$")
    private val FQDN_LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val RESERVED_HANDLES = setOf(
        "www", "api", "mcp", "relay", "tunnel", "edge", "gateway", "proxy",
        "admin", "root", "auth", "oauth", "login", "mail", "smtp", "imap",
        "ns1", "ns2", "dns", "cdn", "static", "assets", "app", "status",
        "docs", "help", "support", "billing", "coremetric", "localhost"
    )
    private val BLOCKED_METADATA_HOSTS = setOf(
        "169.254.169.254",
        "metadata.google.internal",
        "metadata.goog",
        "100.100.100.200"
    )

    fun sanitizeHandle(raw: String): String {
        val cleaned = raw.trim().lowercase()
            .replace(Regex("[^a-z0-9-]+"), "-")
            .replace(Regex("-{2,}"), "-")
            .trim('-')
        return cleaned.take(32).trimEnd('-')
    }

    fun validateHandle(raw: String): Result<String> {
        val candidate = sanitizeHandle(raw)
        if (candidate.length < 3) {
            return Result.failure(IllegalArgumentException("Username handle must be at least 3 characters (letters, numbers, hyphens)."))
        }
        if (candidate.length > 32) {
            return Result.failure(IllegalArgumentException("Username handle must be 32 characters or fewer."))
        }
        if (!HANDLE_REGEX.matches(candidate)) {
            return Result.failure(IllegalArgumentException("Use lowercase letters, numbers, and hyphens only (e.g., frank or frank-fit)."))
        }
        if (candidate in RESERVED_HANDLES) {
            return Result.failure(IllegalArgumentException("'$candidate' is a reserved infrastructure subdomain. Choose a personal handle."))
        }
        return Result.success(candidate)
    }

    fun normalizeBaseDomain(raw: String): String {
        val stripped = raw.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore("#")
            .substringBefore(":")
            .trim('.')
        return stripped.ifBlank { LocalBridgeConfig.DEFAULT_BASE_DOMAIN }
    }

    fun validateBaseDomain(raw: String): Result<String> {
        val domain = normalizeBaseDomain(raw)
        val labels = domain.split(".")
        if (labels.size < 2 || domain.length > 220) {
            return Result.failure(IllegalArgumentException("Enter a valid domain such as mcp.example.org."))
        }
        if (labels.any { !FQDN_LABEL_REGEX.matches(it) } || labels.last().all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("Base domain contains invalid DNS characters."))
        }
        if (domain in BLOCKED_METADATA_HOSTS || AiUrlValidator.isLoopbackOrPrivateLan(domain)) {
            return Result.failure(IllegalArgumentException("Base domain must be a valid public domain name."))
        }
        return Result.success(domain)
    }

    fun validateRelayGatewayUrl(rawUrl: String, allowLocalWs: Boolean = true): Result<String> {
        return app.rynpace.github.data.network.IntegrationTransportPolicy.validateWssRelayEndpoint(
            rawUrl = rawUrl,
            allowLocalWs = allowLocalWs
        )
    }

    fun generateDefaultHandle(suffixLength: Int = 4): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = java.security.SecureRandom()
        val suffix = buildString {
            repeat(suffixLength.coerceIn(3, 8)) {
                append(alphabet[random.nextInt(alphabet.length)])
            }
        }
        return "athlete-$suffix"
    }

    fun suggestAlternateHandle(baseHandle: String): String {
        val base = sanitizeHandle(baseHandle).ifBlank { "athlete" }.take(25).trimEnd('-')
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = java.security.SecureRandom()
        val suffix = buildString {
            repeat(3) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
        return "$base-$suffix"
    }
}

