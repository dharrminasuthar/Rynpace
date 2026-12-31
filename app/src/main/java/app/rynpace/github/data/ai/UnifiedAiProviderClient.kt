package app.rynpace.github.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class AiModelCapabilities(
    val usesMaxCompletionTokens: Boolean = false,
    val supportsTemperature: Boolean = true,
    val usesDeveloperSystemRole: Boolean = false,
    val foldSystemIntoFirstUser: Boolean = false,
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
        val isLegacyO1 = normalized.startsWith("o1-mini") || normalized.startsWith("o1-preview")
        val supportsDeveloperRole = isOpenAiReasoning && !isLegacyO1

        return when (providerType) {
            AiProviderType.OPENAI -> AiModelCapabilities(
                usesMaxCompletionTokens = isOpenAiReasoning,
                supportsTemperature = !isOpenAiReasoning,
                usesDeveloperSystemRole = supportsDeveloperRole,
                foldSystemIntoFirstUser = isLegacyO1,
                requiresAlternatingRoles = false,
                mustStartWithUser = false
            )
            AiProviderType.OPENAI_COMPATIBLE,
            AiProviderType.LM_STUDIO -> AiModelCapabilities(
                usesMaxCompletionTokens = isOpenAiReasoning,
                supportsTemperature = !isOpenAiReasoning,
                usesDeveloperSystemRole = false,
                foldSystemIntoFirstUser = isLegacyO1,
                requiresAlternatingRoles = false,
                mustStartWithUser = false
            )
            AiProviderType.ANTHROPIC -> AiModelCapabilities(
                usesMaxCompletionTokens = false,
                supportsTemperature = true,
                usesDeveloperSystemRole = false,
                foldSystemIntoFirstUser = false,
                requiresAlternatingRoles = true,
                mustStartWithUser = true
            )
            AiProviderType.GEMINI -> AiModelCapabilities(
                usesMaxCompletionTokens = false,
                supportsTemperature = true,
                usesDeveloperSystemRole = false,
                foldSystemIntoFirstUser = false,
                requiresAlternatingRoles = true,
                mustStartWithUser = true
            )
            AiProviderType.OLLAMA -> AiModelCapabilities(
                usesMaxCompletionTokens = false,
                supportsTemperature = true,
                usesDeveloperSystemRole = false,
                foldSystemIntoFirstUser = false,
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
        maxTokens: Int,
        jsonMode: Boolean = false,
        stream: Boolean = false
    ): JSONObject {
        val caps = resolveCapabilities(profile.providerType, profile.modelId)
        val normalizedMessages = normalizeMessagesForProvider(profile.providerType, messages)
        val msgArray = JSONArray()
        var pendingFoldedSystem = ""
        if (systemPrompt.isNotBlank()) {
            if (caps.foldSystemIntoFirstUser) {
                pendingFoldedSystem = systemPrompt.trim()
            } else {
                val sysRole = if (caps.usesDeveloperSystemRole) "developer" else "system"
                msgArray.put(JSONObject().put("role", sysRole).put("content", systemPrompt))
            }
        }
        normalizedMessages.forEach { msg ->
            val roleStr = if (msg.role == AiMessageRole.ASSISTANT) "assistant" else "user"
            val effectiveText = if (roleStr == "user" && pendingFoldedSystem.isNotBlank()) {
                val combined = "Instructions:\n$pendingFoldedSystem\n\nUser request:\n${msg.text}"
                pendingFoldedSystem = ""
                combined
            } else {
                msg.text
            }
            if (!msg.imageBase64Jpeg.isNullOrBlank()) {
                val contentParts = JSONArray()
                    .put(JSONObject().put("type", "text").put("text", effectiveText.ifBlank { "Analyze this image." }))
                    .put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,${msg.imageBase64Jpeg}"))
                    )
                msgArray.put(JSONObject().put("role", roleStr).put("content", contentParts))
            } else {
                msgArray.put(JSONObject().put("role", roleStr).put("content", effectiveText))
            }
        }
        if (pendingFoldedSystem.isNotBlank()) {
            msgArray.put(JSONObject().put("role", "user").put("content", pendingFoldedSystem))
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
            if (jsonMode && !caps.foldSystemIntoFirstUser) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
            if (stream) {
                put("stream", true)
            }
        }
    }

    fun buildAnthropicPayload(
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double,
        maxTokens: Int,
        stream: Boolean = false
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
            if (stream) put("stream", true)
        }
    }

    fun buildGeminiPayload(
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double,
        maxTokens: Int,
        jsonMode: Boolean = false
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

        val genConfig = JSONObject()
            .put("temperature", temperature)
            .put("maxOutputTokens", maxTokens)
            .apply {
                if (jsonMode) put("responseMimeType", "application/json")
            }

        return JSONObject().apply {
            if (systemPrompt.isNotBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                )
            }
            put("contents", contents)
            put("generationConfig", genConfig)
        }
    }

    fun buildOllamaPayload(
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double,
        maxTokens: Int = 1400,
        jsonMode: Boolean = false,
        stream: Boolean = false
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
            put("stream", stream)
            if (jsonMode) put("format", "json")
            put(
                "options",
                JSONObject()
                    .put("temperature", temperature)
                    .put("num_predict", maxTokens.coerceAtLeast(64))
            )
        }
    }

    internal fun extractGeminiVisibleText(root: JSONObject): String {
        val candidates = root.optJSONArray("candidates") ?: return ""
        val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            // Gemini 2.5 thinking models emit intermediate reasoning parts flagged `"thought": true`.
            if (part.optBoolean("thought", false)) continue
            if (!part.isNull("text")) {
                val t = part.optString("text", "")
                if (t.isNotEmpty()) sb.append(t)
            }
        }
        return sb.toString()
    }

    internal fun extractOpenAiMessageContent(root: JSONObject): String {
        val msgObj = root.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?: return ""
        if (msgObj.isNull("content")) return ""
        val raw = msgObj.opt("content") ?: return ""
        return when (raw) {
            is String -> raw
            is JSONArray -> buildString {
                for (i in 0 until raw.length()) {
                    val part = raw.optJSONObject(i) ?: continue
                    if (!part.isNull("text")) append(part.optString("text", ""))
                }
            }
            else -> ""
        }
    }
}

/**
 * Unified pure-OkHttp Bring-Your-Own-Key (BYOK) LLM gateway.
 * Supports Gemini, OpenAI (ChatGPT), Anthropic (Claude), local Ollama, LM Studio,
 * and any OpenAI-compatible server with text, vision multimodal, structured JSON, and SSE streaming.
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
        private val RETRYABLE_HTTP_CODES = setOf(429, 503, 529)
        private val RETRY_DELAYS_MS = longArrayOf(650L, 1500L)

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

    private suspend fun executeWithTransientRetry(request: Request): Pair<Int, String> {
        var attempt = 0
        while (true) {
            val result = executeCancellable(request)
            if (result.first !in RETRYABLE_HTTP_CODES || attempt >= RETRY_DELAYS_MS.size) {
                return result
            }
            delay(RETRY_DELAYS_MS[attempt])
            attempt++
        }
    }

    private suspend fun executeStreamingRequest(
        request: Request,
        onLine: (String) -> Unit
    ): Pair<Int, String> = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        val call = httpClient.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) {
                if (cont.isActive) cont.resumeWith(Result.failure(e))
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                try {
                    response.use { resp ->
                        if (resp.code !in 200..299) {
                            val errBody = readBoundedResponseBody(resp)
                            if (cont.isActive) cont.resumeWith(Result.success(resp.code to errBody))
                            return
                        }
                        val body = resp.body
                        if (body == null) {
                            if (cont.isActive) cont.resumeWith(Result.success(resp.code to ""))
                            return
                        }
                        var totalChars = 0L
                        BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                            var line: String? = reader.readLine()
                            while (line != null && cont.isActive) {
                                totalChars += line.length + 1
                                if (totalChars > MAX_RESPONSE_BYTES) {
                                    throw IOException("AI streaming response exceeded 4 MiB safety limit.")
                                }
                                onLine(line)
                                line = reader.readLine()
                            }
                        }
                        if (cont.isActive) cont.resumeWith(Result.success(resp.code to ""))
                    }
                } catch (t: Throwable) {
                    if (cont.isActive) cont.resumeWith(Result.failure(t))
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

    private fun requiresApiKeyForHost(profile: AiProviderProfile, host: String): Boolean {
        if (!profile.providerType.requiresApiKey) return false
        // Allow keyless local vLLM / llama.cpp / LiteLLM instances configured via Custom OpenAI API.
        if (profile.providerType == AiProviderType.OPENAI_COMPATIBLE && AiUrlValidator.isLoopbackOrPrivateLan(host)) {
            return false
        }
        return true
    }

    suspend fun complete(
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double = 0.4,
        maxTokens: Int = 1400,
        jsonMode: Boolean = false,
        skipTransferReview: Boolean = false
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

        val endpoint = java.net.URI(validatedUrl)
        val host = endpoint.host.orEmpty()
        if (requiresApiKeyForHost(profile, host) && profile.apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter your ${profile.providerType.shortBadge} API key in AI & Agent Studio.")
            )
        }
        if (profile.modelId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Select or enter a model name first."))
        }

        // Freeze all sensitive content before review. Use precisely this snapshot below.
        val destination = "${profile.providerType.displayName} · ${profile.modelId}\n${endpoint.scheme}://$host" +
            (if (endpoint.port >= 0) ":${endpoint.port}" else "")
        val transfer = AiTransfer(destination, providerPolicy(host), systemPrompt, messages.toList())
        if (!skipTransferReview && transferReview?.confirm(transfer) == false) {
            return@withContext Result.failure(IllegalStateException("Request cancelled before sending."))
        }
        val startMs = System.currentTimeMillis()
        try {
            val text = when (profile.providerType) {
                AiProviderType.GEMINI -> callGemini(
                    validatedUrl, profile, transfer.instructions, transfer.messages, temperature, maxTokens, jsonMode
                )
                AiProviderType.ANTHROPIC -> callAnthropic(
                    validatedUrl, profile, transfer.instructions, transfer.messages, temperature, maxTokens
                )
                AiProviderType.OLLAMA -> callOllama(
                    validatedUrl, profile, transfer.instructions, transfer.messages, temperature, maxTokens, jsonMode
                )
                AiProviderType.OPENAI,
                AiProviderType.LM_STUDIO,
                AiProviderType.OPENAI_COMPATIBLE -> callOpenAiCompatible(
                    validatedUrl, profile, transfer.instructions, transfer.messages, temperature, maxTokens, jsonMode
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

    /**
     * Streams completion tokens incrementally via SSE/NDJSON for live chat responsiveness.
     * Falls back automatically to non-streaming [complete] if the server rejects streaming or
     * returns a non-stream payload.
     */
    suspend fun completeStreaming(
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double = 0.4,
        maxTokens: Int = 1400,
        onDelta: (String) -> Unit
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

        val endpoint = java.net.URI(validatedUrl)
        val host = endpoint.host.orEmpty()
        if (requiresApiKeyForHost(profile, host) && profile.apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("Enter your ${profile.providerType.shortBadge} API key in AI & Agent Studio.")
            )
        }
        if (profile.modelId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Select or enter a model name first."))
        }

        val destination = "${profile.providerType.displayName} · ${profile.modelId}\n${endpoint.scheme}://$host" +
            (if (endpoint.port >= 0) ":${endpoint.port}" else "")
        val transfer = AiTransfer(destination, providerPolicy(host), systemPrompt, messages.toList())
        if (transferReview?.confirm(transfer) == false) {
            return@withContext Result.failure(IllegalStateException("Request cancelled before sending."))
        }

        val startMs = System.currentTimeMillis()
        val accumulated = StringBuilder()
        try {
            val request = when (profile.providerType) {
                AiProviderType.GEMINI -> {
                    val payload = AiProviderRequestAdapter.buildGeminiPayload(
                        systemPrompt = transfer.instructions,
                        messages = transfer.messages,
                        temperature = temperature,
                        maxTokens = maxTokens
                    )
                    val modelPath = sanitizeModelIdForPath(profile.modelId)
                    Request.Builder()
                        .url("$validatedUrl/models/$modelPath:streamGenerateContent?alt=sse")
                        .header("x-goog-api-key", profile.apiKey)
                        .header("Accept", "text/event-stream")
                        .post(payload.toString().toRequestBody(jsonMediaType))
                        .build()
                }
                AiProviderType.ANTHROPIC -> {
                    val payload = AiProviderRequestAdapter.buildAnthropicPayload(
                        profile = profile,
                        systemPrompt = transfer.instructions,
                        messages = transfer.messages,
                        temperature = temperature,
                        maxTokens = maxTokens,
                        stream = true
                    )
                    val url = if (validatedUrl.endsWith("/messages")) validatedUrl else "$validatedUrl/messages"
                    Request.Builder()
                        .url(url)
                        .header("x-api-key", profile.apiKey)
                        .header("anthropic-version", "2023-06-01")
                        .header("Accept", "text/event-stream")
                        .post(payload.toString().toRequestBody(jsonMediaType))
                        .build()
                }
                AiProviderType.OLLAMA -> {
                    val payload = AiProviderRequestAdapter.buildOllamaPayload(
                        profile = profile,
                        systemPrompt = transfer.instructions,
                        messages = transfer.messages,
                        temperature = temperature,
                        maxTokens = maxTokens,
                        stream = true
                    )
                    val url = if (validatedUrl.endsWith("/api/chat")) validatedUrl else "$validatedUrl/api/chat"
                    Request.Builder()
                        .url(url)
                        .apply { if (profile.apiKey.isNotBlank()) header("Authorization", "Bearer ${profile.apiKey}") }
                        .post(payload.toString().toRequestBody(jsonMediaType))
                        .build()
                }
                AiProviderType.OPENAI,
                AiProviderType.LM_STUDIO,
                AiProviderType.OPENAI_COMPATIBLE -> {
                    val payload = AiProviderRequestAdapter.buildOpenAiPayload(
                        profile = profile,
                        systemPrompt = transfer.instructions,
                        messages = transfer.messages,
                        temperature = temperature,
                        maxTokens = maxTokens,
                        stream = true
                    )
                    val url = if (validatedUrl.endsWith("/chat/completions")) validatedUrl else "$validatedUrl/chat/completions"
                    Request.Builder()
                        .url(url)
                        .apply { if (profile.apiKey.isNotBlank()) header("Authorization", "Bearer ${profile.apiKey}") }
                        .header("Accept", "text/event-stream")
                        .post(payload.toString().toRequestBody(jsonMediaType))
                        .build()
                }
            }

            val rawNonStreamFallback = StringBuilder()
            val (statusCode, errBody) = executeStreamingRequest(request) { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@executeStreamingRequest
                when (profile.providerType) {
                    AiProviderType.OLLAMA -> {
                        val delta = runCatching {
                            val obj = JSONObject(trimmed)
                            val msg = obj.optJSONObject("message")
                            if (msg != null && !msg.isNull("content")) msg.optString("content", "") else ""
                        }.getOrDefault("")
                        if (delta.isNotEmpty()) {
                            accumulated.append(delta)
                            onDelta(delta)
                        }
                    }
                    AiProviderType.GEMINI -> {
                        if (trimmed.startsWith("data:")) {
                            val data = trimmed.removePrefix("data:").trim()
                            if (data.isNotEmpty() && data != "[DONE]") {
                                val delta = runCatching {
                                    AiProviderRequestAdapter.extractGeminiVisibleText(JSONObject(data))
                                }.getOrDefault("")
                                if (delta.isNotEmpty()) {
                                    accumulated.append(delta)
                                    onDelta(delta)
                                }
                            }
                        } else {
                            rawNonStreamFallback.append(trimmed)
                        }
                    }
                    AiProviderType.ANTHROPIC -> {
                        if (trimmed.startsWith("data:")) {
                            val data = trimmed.removePrefix("data:").trim()
                            if (data.isNotEmpty() && data != "[DONE]") {
                                val delta = runCatching {
                                    val obj = JSONObject(data)
                                    if (obj.optString("type") == "content_block_delta") {
                                        val d = obj.optJSONObject("delta")
                                        if (d?.optString("type") == "text_delta" && !d.isNull("text")) {
                                            d.optString("text", "")
                                        } else ""
                                    } else ""
                                }.getOrDefault("")
                                if (delta.isNotEmpty()) {
                                    accumulated.append(delta)
                                    onDelta(delta)
                                }
                            }
                        } else if (trimmed.startsWith("{")) {
                            rawNonStreamFallback.append(trimmed)
                        }
                    }
                    AiProviderType.OPENAI,
                    AiProviderType.LM_STUDIO,
                    AiProviderType.OPENAI_COMPATIBLE -> {
                        if (trimmed.startsWith("data:")) {
                            val data = trimmed.removePrefix("data:").trim()
                            if (data.isNotEmpty() && data != "[DONE]") {
                                val delta = runCatching {
                                    val obj = JSONObject(data)
                                    val choice = obj.optJSONArray("choices")?.optJSONObject(0)
                                    val deltaObj = choice?.optJSONObject("delta")
                                    when {
                                        deltaObj != null && !deltaObj.isNull("content") -> deltaObj.optString("content", "")
                                        choice?.optJSONObject("message") != null ->
                                            AiProviderRequestAdapter.extractOpenAiMessageContent(obj)
                                        else -> ""
                                    }
                                }.getOrDefault("")
                                if (delta.isNotEmpty()) {
                                    accumulated.append(delta)
                                    onDelta(delta)
                                }
                            }
                        } else if (trimmed.startsWith("{")) {
                            rawNonStreamFallback.append(trimmed)
                        }
                    }
                }
            }

            if (statusCode !in 200..299) {
                throw IllegalStateException("${profile.providerType.shortBadge} HTTP $statusCode: ${extractErrorSummary(errBody)}")
            }

            // If a mock or custom proxy ignored stream=true and returned a single JSON object, parse it cleanly.
            if (accumulated.isEmpty() && rawNonStreamFallback.isNotEmpty()) {
                val parsedFallback = runCatching {
                    val root = JSONObject(rawNonStreamFallback.toString())
                    when (profile.providerType) {
                        AiProviderType.GEMINI -> AiProviderRequestAdapter.extractGeminiVisibleText(root)
                        AiProviderType.ANTHROPIC -> {
                            val arr = root.optJSONArray("content")
                            buildString {
                                if (arr != null) {
                                    for (i in 0 until arr.length()) {
                                        val b = arr.optJSONObject(i)
                                        if (b?.optString("type") == "text") append(b.optString("text", ""))
                                    }
                                }
                            }
                        }
                        AiProviderType.OLLAMA -> root.optJSONObject("message")?.optString("content", "").orEmpty()
                        else -> AiProviderRequestAdapter.extractOpenAiMessageContent(root)
                    }
                }.getOrDefault("")
                if (parsedFallback.isNotEmpty()) {
                    accumulated.append(parsedFallback)
                    onDelta(parsedFallback)
                }
            }

            val finalText = accumulated.toString().trim()
            if (finalText.isBlank()) {
                throw IllegalStateException("${profile.name} returned an empty response.")
            }
            Result.success(
                AiCompletionResult(
                    text = finalText,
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
            maxTokens = 256,
            skipTransferReview = true
        )
    }

    suspend fun fetchAvailableModels(profile: AiProviderProfile): Result<List<String>> = withContext(Dispatchers.IO) {
        val allowLocalHttp = profile.providerType == AiProviderType.OLLAMA ||
            profile.providerType == AiProviderType.LM_STUDIO ||
            profile.providerType == AiProviderType.OPENAI_COMPATIBLE
        val baseUrl = AiUrlValidator.validateEndpoint(profile.baseUrl, allowLocalHttp)
            .getOrElse { return@withContext Result.failure(it) }

        if (profile.providerType == AiProviderType.ANTHROPIC && profile.apiKey.isBlank()) {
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
                AiProviderType.ANTHROPIC -> Request.Builder()
                    .url("$baseUrl/models")
                    .header("x-api-key", profile.apiKey)
                    .header("anthropic-version", "2023-06-01")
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
                if (profile.providerType == AiProviderType.ANTHROPIC && statusCode == 404) {
                    return@withContext Result.success(profile.providerType.curatedModels)
                }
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
            }.distinct().take(150)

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
        maxTokens: Int,
        jsonMode: Boolean
    ): String {
        val payload = AiProviderRequestAdapter.buildGeminiPayload(
            systemPrompt = systemPrompt,
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens,
            jsonMode = jsonMode
        )

        val modelPath = sanitizeModelIdForPath(profile.modelId)
        val request = Request.Builder()
            .url("$baseUrl/models/$modelPath:generateContent")
            .header("x-goog-api-key", profile.apiKey)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        val (statusCode, body) = executeWithTransientRetry(request)
        if (statusCode !in 200..299) {
            throw IllegalStateException("Gemini HTTP $statusCode: ${extractErrorSummary(body)}")
        }
        val root = JSONObject(body)
        return AiProviderRequestAdapter.extractGeminiVisibleText(root)
            .ifBlank { throw IllegalStateException("Gemini returned an empty response.") }
    }

    private suspend fun callOpenAiCompatible(
        baseUrl: String,
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<AiRequestMessage>,
        temperature: Double,
        maxTokens: Int,
        jsonMode: Boolean
    ): String {
        val payload = AiProviderRequestAdapter.buildOpenAiPayload(
            profile = profile,
            systemPrompt = systemPrompt,
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens,
            jsonMode = jsonMode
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

        val (statusCode, body) = executeWithTransientRetry(request)
        if (statusCode !in 200..299) {
            throw IllegalStateException("${profile.providerType.shortBadge} HTTP $statusCode: ${extractErrorSummary(body)}")
        }
        val root = JSONObject(body)
        val content = AiProviderRequestAdapter.extractOpenAiMessageContent(root)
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

        val (statusCode, body) = executeWithTransientRetry(request)
        if (statusCode !in 200..299) {
            throw IllegalStateException("Claude HTTP $statusCode: ${extractErrorSummary(body)}")
        }
        val root = JSONObject(body)
        val contentArr = root.optJSONArray("content")
        val sb = StringBuilder()
        if (contentArr != null) {
            for (i in 0 until contentArr.length()) {
                val block = contentArr.optJSONObject(i)
                if (block?.optString("type") == "text" && !block.isNull("text")) {
                    sb.append(block.optString("text", ""))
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
        temperature: Double,
        maxTokens: Int,
        jsonMode: Boolean
    ): String {
        val payload = AiProviderRequestAdapter.buildOllamaPayload(
            profile = profile,
            systemPrompt = systemPrompt,
            messages = messages,
            temperature = temperature,
            maxTokens = maxTokens,
            jsonMode = jsonMode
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

        val (statusCode, body) = executeWithTransientRetry(request)
        if (statusCode !in 200..299) {
            throw IllegalStateException("Ollama HTTP $statusCode: ${extractErrorSummary(body)}")
        }
        val root = JSONObject(body)
        val msgObj = root.optJSONObject("message")
        val content = if (msgObj != null && !msgObj.isNull("content")) msgObj.optString("content", "") else ""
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
