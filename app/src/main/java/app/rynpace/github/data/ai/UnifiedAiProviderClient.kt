package app.rynpace.github.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AiModelCapabilities(
    val usesMaxCompletionTokens: Boolean = false,
    val supportsTemperature: Boolean = true,
    val usesDeveloperSystemRole: Boolean = false,
    val requiresAlternatingRoles: Boolean = false,
    val mustStartWithUser: Boolean = false
)

object AiProviderRequestAdapter {

    /**
     * Anchored matcher for OpenAI reasoning / GPT-5 family models that require
     * `max_completion_tokens` instead of legacy `max_tokens` (#124).
     * Recognizes base IDs (`o1`, `o3`, `o4`, `gpt-5`), hyphenated suffixes (`gpt-5-mini`,
     * `o3-mini`, `o4-mini-2025-04-16`), and dotted minor/dated versions (`gpt-5.1`,
     * `gpt-5.1-2025-11-13`, `gpt-5.2-pro`), while excluding unrelated families (`gpt-4o`, `gpt-4.1`).
     */
    private val openAiReasoningFamilyRegex = Regex("^(?:o[134]|gpt-5)(?:[.-][a-z0-9._-]+)?$")

    fun resolveCapabilities(providerType: AiProviderType, modelId: String): AiModelCapabilities {
        val normalized = modelId.trim().substringAfterLast('/').lowercase()
        val isOpenAiReasoning = openAiReasoningFamilyRegex.matches(normalized)
        val supportsDeveloperRole = isOpenAiReasoning &&
            !normalized.startsWith("o1-mini") &&
            !normalized.startsWith("o1-preview")

        return when (providerType) {
            AiProviderType.OPENAI -> AiModelCapabilities(
                usesMaxCompletionTokens = isOpenAiReasoning,
                supportsTemperature = !isOpenAiReasoning,
                usesDeveloperSystemRole = supportsDeveloperRole,
                requiresAlternatingRoles = false,
                mustStartWithUser = false
            )
            AiProviderType.OPENAI_COMPATIBLE,
            AiProviderType.LM_STUDIO -> AiModelCapabilities(
                usesMaxCompletionTokens = isOpenAiReasoning,
                supportsTemperature = !isOpenAiReasoning,
                usesDeveloperSystemRole = false,
                requiresAlternatingRoles = false,
                mustStartWithUser = false
            )
            AiProviderType.ANTHROPIC -> AiModelCapabilities(
                usesMaxCompletionTokens = false,
                supportsTemperature = true,
                usesDeveloperSystemRole = false,
                requiresAlternatingRoles = true,
                mustStartWithUser = true
            )
            AiProviderType.GEMINI -> AiModelCapabilities(
                usesMaxCompletionTokens = false,
                supportsTemperature = true,
                usesDeveloperSystemRole = false,
                requiresAlternatingRoles = true,
                mustStartWithUser = true
            )
            AiProviderType.OLLAMA -> AiModelCapabilities(
                usesMaxCompletionTokens = false,
                supportsTemperature = true,
                usesDeveloperSystemRole = false,
                requiresAlternatingRoles = false,
                mustStartWithUser = false
            )
        }
    }

    /**
     * Truncates conversation history FIRST (when [maxHistoryMessages] is provided), then normalizes
     * message roles so strict providers (Anthropic, Gemini) never receive leading assistant turns,
     * orphaned system entries, empty parts, or consecutive same-role turns.
     */
    fun normalizeMessagesForProvider(
        providerType: AiProviderType,
        messages: List<AiRequestMessage>,
        maxHistoryMessages: Int? = null
    ): List<AiRequestMessage> {
        val capabilities = resolveCapabilities(providerType, "")
        val nonSystem = messages
            .filter { it.role != AiMessageRole.SYSTEM }
            .filter { it.text.isNotBlank() || !it.imageBase64Jpeg.isNullOrBlank() }
            .map { msg ->
                if (msg.role == AiMessageRole.TOOL) msg.copy(role = AiMessageRole.USER) else msg
            }

        val truncated = if (maxHistoryMessages != null && maxHistoryMessages > 0 && nonSystem.size > maxHistoryMessages) {
            nonSystem.takeLast(maxHistoryMessages)
        } else {
            nonSystem
        }

        val withoutLeadingAssistant = if (capabilities.mustStartWithUser || maxHistoryMessages != null) {
            truncated.dropWhile { it.role == AiMessageRole.ASSISTANT }
        } else {
            truncated
        }

        if (!capabilities.requiresAlternatingRoles) {
            // Even for permissive providers, collapse consecutive identical-role turns caused by failed retries
            return mergeConsecutiveSameRole(withoutLeadingAssistant)
        }
        return mergeConsecutiveSameRole(withoutLeadingAssistant)
    }

    private fun mergeConsecutiveSameRole(messages: List<AiRequestMessage>): List<AiRequestMessage> {
        if (messages.size <= 1) return messages
        val merged = mutableListOf<AiRequestMessage>()
        for (msg in messages) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.role == msg.role) {
                val combinedText = listOf(prev.text.trim(), msg.text.trim())
                    .filter { it.isNotBlank() }
                    .joinToString("\n\n")
                val combinedImage = msg.imageBase64Jpeg ?: prev.imageBase64Jpeg
                merged[merged.lastIndex] = prev.copy(
                    text = combinedText,
                    imageBase64Jpeg = combinedImage
                )
            } else {
                merged.add(msg)
            }
        }
        return merged
    }

    fun buildOpenAiPayload(
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double,
        maxTokens: Int
    ): JSONObject {
        val caps = resolveCapabilities(profile.providerType, profile.modelId)
        val normalizedMessages = normalizeMessagesForProvider(profile.providerType, messages)
        val msgArray = JSONArray()
        if (systemPrompt.isNotBlank()) {
            val sysRole = if (caps.usesDeveloperSystemRole) "developer" else "system"
            msgArray.put(JSONObject().put("role", sysRole).put("content", systemPrompt))
        }
        normalizedMessages.forEach { msg ->
            val roleStr = if (msg.role == AiMessageRole.ASSISTANT) "assistant" else "user"
            if (!msg.imageBase64Jpeg.isNullOrBlank()) {
                val contentParts = JSONArray()
                    .put(JSONObject().put("type", "text").put("text", msg.text.ifBlank { "Analyze this image." }))
                    .put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,${msg.imageBase64Jpeg}"))
                    )
                msgArray.put(JSONObject().put("role", roleStr).put("content", contentParts))
            } else {
                msgArray.put(JSONObject().put("role", roleStr).put("content", msg.text))
            }
        }

        return JSONObject().apply {
            put("model", profile.modelId)
            put("messages", msgArray)
            if (caps.supportsTemperature) {
                put("temperature", temperature)
            }
            if (caps.usesMaxCompletionTokens) {
                put("max_completion_tokens", maxTokens)
            } else {
                put("max_tokens", maxTokens)
            }
        }
    }

    fun buildAnthropicPayload(
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double,
        maxTokens: Int
    ): JSONObject {
        val normalizedMessages = normalizeMessagesForProvider(AiProviderType.ANTHROPIC, messages)
        val msgArray = JSONArray()
        normalizedMessages.forEach { msg ->
            val roleStr = if (msg.role == AiMessageRole.ASSISTANT) "assistant" else "user"
            if (!msg.imageBase64Jpeg.isNullOrBlank()) {
                val contentBlocks = JSONArray()
                    .put(
                        JSONObject()
                            .put("type", "image")
                            .put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", "image/jpeg")
                                    .put("data", msg.imageBase64Jpeg)
                            )
                    )
                    .put(JSONObject().put("type", "text").put("text", msg.text.ifBlank { "Analyze this meal image." }))
                msgArray.put(JSONObject().put("role", roleStr).put("content", contentBlocks))
            } else {
                msgArray.put(JSONObject().put("role", roleStr).put("content", msg.text))
            }
        }

        return JSONObject().apply {
            put("model", profile.modelId)
            put("max_tokens", maxTokens)
            put("temperature", temperature)
            if (systemPrompt.isNotBlank()) put("system", systemPrompt)
            put("messages", msgArray)
        }
    }

    fun buildGeminiPayload(
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double,
        maxTokens: Int
    ): JSONObject {
        val normalizedMessages = normalizeMessagesForProvider(AiProviderType.GEMINI, messages)
        val contents = JSONArray()
        normalizedMessages.forEach { msg ->
            val parts = JSONArray()
            if (msg.text.isNotBlank()) {
                parts.put(JSONObject().put("text", msg.text))
            }
            if (!msg.imageBase64Jpeg.isNullOrBlank()) {
                parts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", msg.imageBase64Jpeg)
                    )
                )
            }
            if (parts.length() > 0) {
                contents.put(
                    JSONObject()
                        .put("role", if (msg.role == AiMessageRole.ASSISTANT) "model" else "user")
                        .put("parts", parts)
                )
            }
        }

        return JSONObject().apply {
            if (systemPrompt.isNotBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                )
            }
            put("contents", contents)
            put(
                "generationConfig",
                JSONObject()
                    .put("temperature", temperature)
                    .put("maxOutputTokens", maxTokens)
            )
        }
    }

    fun buildOllamaPayload(
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double
    ): JSONObject {
        val normalizedMessages = normalizeMessagesForProvider(AiProviderType.OLLAMA, messages)
        val msgArray = JSONArray()
        if (systemPrompt.isNotBlank()) {
            msgArray.put(JSONObject().put("role", "system").put("content", systemPrompt))
        }
        normalizedMessages.forEach { msg ->
            val roleStr = if (msg.role == AiMessageRole.ASSISTANT) "assistant" else "user"
            val obj = JSONObject()
                .put("role", roleStr)
                .put("content", msg.text)
            if (!msg.imageBase64Jpeg.isNullOrBlank()) {
                obj.put("images", JSONArray().put(msg.imageBase64Jpeg))
            }
            msgArray.put(obj)
        }

        return JSONObject().apply {
            put("model", profile.modelId)
            put("messages", msgArray)
            put("stream", false)
            put("options", JSONObject().put("temperature", temperature))
        }
    }
}

/**
 * Unified pure-OkHttp Bring-Your-Own-Key (BYOK) LLM gateway.
 * Supports Gemini, OpenAI (ChatGPT), Anthropic (Claude), local Ollama, LM Studio,
 * and any OpenAI-compatible server with text and vision multimodal payloads.
 */
class UnifiedAiProviderClient(
    httpClient: OkHttpClient = app.rynpace.github.data.network.IntegrationTransportPolicy.newAuthenticatedClient(
        connectTimeoutSec = 20,
        readTimeoutSec = 90,
        writeTimeoutSec = 30
    ),
    val transferReview: AiTransferReview? = null
) {
    companion object {
        const val MAX_RESPONSE_BYTES: Long = 4L * 1024L * 1024L // 4 MiB response body cap (#268)
        private val SAFE_MODEL_ID_REGEX = Regex("^[A-Za-z0-9._:@+-]{1,128}$")

        fun sanitizeModelIdForPath(rawModelId: String): String {
            val trimmed = rawModelId.trim().removePrefix("models/")
            require(trimmed.isNotBlank() && !trimmed.contains("..") && SAFE_MODEL_ID_REGEX.matches(trimmed)) {
                "Invalid model ID format."
            }
            return java.net.URLEncoder.encode(trimmed, "UTF-8").replace("+", "%20")
        }
    }

    private val httpClient: OkHttpClient =
        app.rynpace.github.data.network.IntegrationTransportPolicy.hardenAuthenticatedClient(httpClient)
            .newBuilder()
            .callTimeout(110, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private suspend fun executeCancellable(request: Request): Pair<Int, String> =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val call = httpClient.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWith(Result.failure(e))
                    }
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    try {
                        response.use { resp ->
                            val body = readBoundedResponseBody(resp)
                            if (cont.isActive) {
                                cont.resumeWith(Result.success(resp.code to body))
                            }
                        }
                    } catch (t: Throwable) {
                        if (cont.isActive) {
                            cont.resumeWith(Result.failure(t))
                        }
                    }
                }
            })
        }

    private fun readBoundedResponseBody(resp: okhttp3.Response): String {
        val body = resp.body ?: return ""
        val declaredLen = body.contentLength()
        if (declaredLen > MAX_RESPONSE_BYTES) {
            throw IOException("AI provider response exceeded 4 MiB safety limit.")
        }
        val source = body.source()
        source.request(MAX_RESPONSE_BYTES + 1L)
        val buffer = source.buffer
        if (buffer.size > MAX_RESPONSE_BYTES) {
            throw IOException("AI provider response exceeded 4 MiB safety limit.")
        }
        return buffer.clone().readString(Charsets.UTF_8)
    }

    suspend fun complete(
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double = 0.4,
        maxTokens: Int = 1400
    ): Result<AiCompletionResult> = withContext(Dispatchers.IO) {
        val allowLocalHttp = profile.providerType == AiProviderType.OLLAMA ||
            profile.providerType == AiProviderType.LM_STUDIO ||
            profile.providerType == AiProviderType.OPENAI_COMPATIBLE
        val endpointKind = if (allowLocalHttp) {
            app.rynpace.github.data.network.IntegrationTransportPolicy.EndpointKind.LOCAL_AI_PROVIDER
        } else {
            app.rynpace.github.data.network.IntegrationTransportPolicy.EndpointKind.REMOTE_AI_PROVIDER
        }
        val validatedUrl = app.rynpace.github.data.network.IntegrationTransportPolicy.validateHttpEndpoint(
            rawUrl = profile.baseUrl,
            kind = endpointKind,
            allowLocalCleartext = allowLocalHttp
        ).getOrElse { return@withContext Result.failure(it) }

        if (profile.providerType.requiresApiKey && profile.apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter your ${profile.providerType.shortBadge} API key in AI & Agent Studio.")
            )
        }
        if (profile.modelId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Select or enter a model name first."))
        }

        // Freeze all sensitive content before review. Use precisely this snapshot below.
        val endpoint = java.net.URI(validatedUrl)
        val host = endpoint.host.orEmpty()
        val destination = "${profile.providerType.displayName} · ${profile.modelId}\n${endpoint.scheme}://$host" +
            (if (endpoint.port >= 0) ":${endpoint.port}" else "")
        val transfer = AiTransfer(destination, providerPolicy(host), systemPrompt, messages.toList())
        if (transferReview?.confirm(transfer) == false) {
            return@withContext Result.failure(IllegalStateException("Request cancelled before sending."))
        }
        val startMs = System.currentTimeMillis()
        try {
            val text = when (profile.providerType) {
                AiProviderType.GEMINI -> callGemini(validatedUrl, profile, transfer.instructions, transfer.messages, temperature, maxTokens)
                AiProviderType.ANTHROPIC -> callAnthropic(validatedUrl, profile, transfer.instructions, transfer.messages, temperature, maxTokens)
                AiProviderType.OLLAMA -> callOllama(validatedUrl, profile, transfer.instructions, transfer.messages, temperature)
                AiProviderType.OPENAI,
                AiProviderType.LM_STUDIO,
                AiProviderType.OPENAI_COMPATIBLE -> callOpenAiCompatible(
                    validatedUrl, profile, transfer.instructions, transfer.messages, temperature, maxTokens
                )
            }
            Result.success(
                AiCompletionResult(
                    text = text.trim(),
                    latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                    providerLabel = "${profile.name} (${profile.modelId})"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            val hint = if (profile.providerType == AiProviderType.OLLAMA || profile.providerType == AiProviderType.LM_STUDIO) {
                " Make sure the local server is running on loopback (127.0.0.1 / 10.0.2.2) or behind an https:// proxy."
            } else ""
            Result.failure(Exception("Could not reach ${profile.name}: ${e.localizedMessage ?: "network error"}.$hint"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun testConnection(profile: AiProviderProfile): Result<AiCompletionResult> {
        return complete(
            profile = profile,
            systemPrompt = "You are a connectivity test. Reply with exactly: OK",
            messages = listOf(AiRequestMessage(AiMessageRole.USER, "Ping")),
            temperature = 0.0,
            maxTokens = 32
        )
    }

    suspend fun fetchAvailableModels(profile: AiProviderProfile): Result<List<String>> = withContext(Dispatchers.IO) {
        val allowLocalHttp = profile.providerType == AiProviderType.OLLAMA ||
            profile.providerType == AiProviderType.LM_STUDIO ||
            profile.providerType == AiProviderType.OPENAI_COMPATIBLE
        val baseUrl = AiUrlValidator.validateEndpoint(profile.baseUrl, allowLocalHttp)
            .getOrElse { return@withContext Result.failure(it) }

        if (profile.providerType == AiProviderType.ANTHROPIC) {
            return@withContext Result.success(profile.providerType.curatedModels)
        }

        try {
            val request = when (profile.providerType) {
                AiProviderType.OLLAMA -> Request.Builder()
                    .url("$baseUrl/api/tags")
                    .get()
                    .build()
                AiProviderType.GEMINI -> Request.Builder()
                    .url("$baseUrl/models")
                    .apply { if (profile.apiKey.isNotBlank()) header("x-goog-api-key", profile.apiKey) }
                    .get()
                    .build()
                else -> Request.Builder()
                    .url("$baseUrl/models")
                    .apply { if (profile.apiKey.isNotBlank()) header("Authorization", "Bearer ${profile.apiKey}") }
                    .get()
                    .build()
            }

            val (statusCode, body) = executeCancellable(request)
            if (statusCode !in 200..299) {
                return@withContext Result.failure(Exception("Model list failed (HTTP $statusCode): ${extractErrorSummary(body)}"))
            }
            val json = JSONObject(body)
            val models = when (profile.providerType) {
                AiProviderType.OLLAMA -> {
                    val arr = json.optJSONArray("models") ?: JSONArray()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val name = arr.getJSONObject(i).optString("name")
                            if (name.isNotBlank()) add(name)
                        }
                    }
                }
                AiProviderType.GEMINI -> {
                    val arr = json.optJSONArray("models") ?: JSONArray()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val item = arr.getJSONObject(i)
                            val methods = item.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                            val name = item.optString("name").removePrefix("models/")
                            if (name.isNotBlank() && methods.contains("generateContent")) add(name)
                        }
                    }
                }
                else -> {
                    val arr = json.optJSONArray("data") ?: JSONArray()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val id = arr.getJSONObject(i).optString("id")
                            if (id.isNotBlank()) add(id)
                        }
                    }
                }
            }.distinct().take(40)

            Result.success(if (models.isNotEmpty()) models else profile.providerType.curatedModels)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(Exception("Could not list models: ${e.localizedMessage ?: "network error"}"))
        }
    }

    private suspend fun callGemini(
        baseUrl: String,
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double,
        maxTokens: Int
    ): String {
        val payload = AiProviderRequestAdapter.buildGeminiPayload(
            systemPrompt = systemPrompt,
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens
        )

        val modelPath = sanitizeModelIdForPath(profile.modelId)
        val request = Request.Builder()
            .url("$baseUrl/models/$modelPath:generateContent")
            .header("x-goog-api-key", profile.apiKey)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val (statusCode, body) = executeCancellable(request)
        if (statusCode !in 200..299) {
            throw IllegalStateException("Gemini HTTP $statusCode: ${extractErrorSummary(body)}")
        }
        val root = JSONObject(body)
        val candidates = root.optJSONArray("candidates")
        val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (t.isNotBlank()) sb.append(t)
            }
        }
        return sb.toString().ifBlank { throw IllegalStateException("Gemini returned an empty response.") }
    }

    private suspend fun callOpenAiCompatible(
        baseUrl: String,
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double,
        maxTokens: Int
    ): String {
        val payload = AiProviderRequestAdapter.buildOpenAiPayload(
            profile = profile,
            systemPrompt = systemPrompt,
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens
        )

        val endpoint = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"
        val request = Request.Builder()
            .url(endpoint)
            .apply {
                if (profile.apiKey.isNotBlank()) {
                    header("Authorization", "Bearer ${profile.apiKey}")
                }
            }
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val (statusCode, body) = executeCancellable(request)
        if (statusCode !in 200..299) {
            throw IllegalStateException("${profile.providerType.shortBadge} HTTP $statusCode: ${extractErrorSummary(body)}")
        }
        val root = JSONObject(body)
        val content = root.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content")
            .orEmpty()
        return content.ifBlank { throw IllegalStateException("${profile.name} returned an empty response.") }
    }

    private suspend fun callAnthropic(
        baseUrl: String,
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double,
        maxTokens: Int
    ): String {
        val payload = AiProviderRequestAdapter.buildAnthropicPayload(
            profile = profile,
            systemPrompt = systemPrompt,
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens
        )

        val endpoint = if (baseUrl.endsWith("/messages")) baseUrl else "$baseUrl/messages"
        val request = Request.Builder()
            .url(endpoint)
            .header("x-api-key", profile.apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val (statusCode, body) = executeCancellable(request)
        if (statusCode !in 200..299) {
            throw IllegalStateException("Claude HTTP $statusCode: ${extractErrorSummary(body)}")
        }
        val root = JSONObject(body)
        val contentArr = root.optJSONArray("content")
        val sb = StringBuilder()
        if (contentArr != null) {
            for (i in 0 until contentArr.length()) {
                val block = contentArr.optJSONObject(i)
                if (block?.optString("type") == "text") {
                    sb.append(block.optString("text"))
                }
            }
        }
        return sb.toString().ifBlank { throw IllegalStateException("Claude returned an empty response.") }
    }

    private suspend fun callOllama(
        baseUrl: String,
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double
    ): String {
        val payload = AiProviderRequestAdapter.buildOllamaPayload(
            profile = profile,
            systemPrompt = systemPrompt,
            messages = messages,
            temperature = temperature
        )

        val endpoint = if (baseUrl.endsWith("/api/chat")) baseUrl else "$baseUrl/api/chat"
        val request = Request.Builder()
            .url(endpoint)
            .apply {
                if (profile.apiKey.isNotBlank()) {
                    header("Authorization", "Bearer ${profile.apiKey}")
                }
            }
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val (statusCode, body) = executeCancellable(request)
        if (statusCode !in 200..299) {
            throw IllegalStateException("Ollama HTTP $statusCode: ${extractErrorSummary(body)}")
        }
        val root = JSONObject(body)
        val content = root.optJSONObject("message")?.optString("content").orEmpty()
        return content.ifBlank { throw IllegalStateException("Ollama returned an empty response.") }
    }

    private fun extractErrorSummary(body: String): String {
        if (body.isBlank()) return "Empty error response"
        return runCatching {
            val json = JSONObject(body)
            json.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: json.optString("error").takeIf { it.isNotBlank() }
                ?: json.optString("message").takeIf { it.isNotBlank() }
                ?: body.take(180)
        }.getOrElse { body.take(180) }
    }
}
