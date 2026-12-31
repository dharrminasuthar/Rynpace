package app.rynpace.github.shared.ai

import app.rynpace.github.shared.store.RynpaceDiaryState
import app.rynpace.github.shared.store.RynpaceDiaryStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

enum class SharedAiProvider(
    val displayName: String,
    val shortLabel: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val requiresApiKey: Boolean,
) {
    GEMINI(
        displayName = "Google Gemini",
        shortLabel = "Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-2.5-flash",
        requiresApiKey = true,
    ),
    OPENAI(
        displayName = "OpenAI",
        shortLabel = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4.1-mini",
        requiresApiKey = true,
    ),
    ANTHROPIC(
        displayName = "Anthropic Claude",
        shortLabel = "Claude",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultModel = "claude-sonnet-4-6",
        requiresApiKey = true,
    ),
    OLLAMA(
        displayName = "Ollama (Local)",
        shortLabel = "Ollama",
        defaultBaseUrl = "http://127.0.0.1:11434",
        defaultModel = "llama3.2",
        requiresApiKey = false,
    ),
    OPENAI_COMPATIBLE(
        displayName = "OpenRouter / Custom",
        shortLabel = "Custom",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "openai/gpt-4.1-mini",
        requiresApiKey = true,
    );

    companion object {
        fun fromName(name: String): SharedAiProvider =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: GEMINI
    }
}

enum class SharedAiProposalType(val label: String) {
    LOG_FOOD("Log Food"),
    LOG_WATER("Log Water"),
    LOG_WORKOUT("Log Workout"),
    LOG_WEIGHT("Log Weight"),
}

data class SharedAiProposal(
    val id: String,
    val type: SharedAiProposalType,
    val title: String,
    val summary: String,
    val payloadJson: String,
    val applied: Boolean = false,
)

data class SharedAiMessage(
    val id: String,
    val isUser: Boolean,
    val content: String,
    val providerLabel: String = "",
    val proposals: List<SharedAiProposal> = emptyList(),
)

data class SharedAiHttpSpec(
    val url: String,
    val headers: Map<String, String>,
    val bodyJson: String,
)

/**
 * Pure-Kotlin cross-platform BYOK AI Coach engine shared across iOS and Android/JVM.
 * Handles diary snapshot formatting, provider request serialization, response parsing
 * (filtering Gemini thinking tokens & OpenAI null content), and human-in-the-loop proposals.
 */
object SharedAiCoachEngine {
    const val VAULT_API_KEY_SLOT = "rynpace_byok_ai_api_key"

    private val json = Json { ignoreUnknownKeys = true }
    private val reasoningRegex = Regex("^(?:o[134]|gpt-5)(?:[.-][a-z0-9._-]+)?$")
    private val proposeRegex = Regex(
        """<(rynpace_propose|coremetric_propose)\b([^>]*)>(.*?)</\1\s*>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val typeAttrRegex = Regex("""type\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""", RegexOption.IGNORE_CASE)

    fun buildDiarySnapshot(
        state: RynpaceDiaryState,
        shareToday: Boolean,
        shareWorkouts: Boolean,
        shareBiometrics: Boolean,
    ): String = buildString {
        appendLine("Units: ${if (state.usePounds) "lb" else "kg"}, mL")
        appendLine("Diary entries are partial. Missing entries are unknown.")
        if (shareToday) {
            appendLine(
                "Today Fuel: ${state.consumedCalories} / ${state.effectiveCalorieTarget} kcal | " +
                    "Protein ${state.consumedProteinG.roundToInt()}/${state.proteinTargetG}g | " +
                    "Carbs ${state.consumedCarbsG.roundToInt()}/${state.carbsTargetG}g | " +
                    "Fat ${state.consumedFatG.roundToInt()}/${state.fatTargetG}g"
            )
            appendLine("Today Water: ${state.waterMl} / ${state.waterTargetMl} mL | Steps: ${state.stepsToday} / ${state.stepTarget}")
            if (state.foods.isNotEmpty()) {
                val items = state.foods.take(6).joinToString("; ") { "${it.name} (${it.calories} kcal)" }
                appendLine("Today Foods: $items")
            }
        }
        if (shareWorkouts) {
            if (state.workoutSets.isEmpty()) {
                appendLine("Today Workouts: None logged yet")
            } else {
                val grouped = state.workoutSets.groupBy { it.exerciseName }.entries.take(5).joinToString(", ") { (name, sets) ->
                    val top = sets.maxByOrNull { it.weightKg * it.reps }
                    val load = if (top != null && top.weightKg > 0.0) "${top.weightKg.roundToInt()}kg×${top.reps}" else "${top?.reps ?: 0} reps"
                    "$name ${sets.size}s ($load)"
                }
                appendLine("Today Training (${state.workoutSets.size} sets, ${state.totalVolumeKg.roundToInt()} kg vol): $grouped")
            }
        }
        if (shareBiometrics) {
            val weightStr = state.latestWeightKg?.let { "${(it * 10.0).roundToInt() / 10.0} kg" } ?: "Not logged"
            appendLine("Latest Weight: $weightStr | Sleep: ${state.sleepHours}h | Resting HR: ${state.restingHrBpm} bpm")
        }
    }.trim()

    fun buildSystemPrompt(diarySnapshot: String): String = buildString {
        appendLine("You are Rynpace AI Coach, a concise, evidence-based strength, nutrition, and recovery coach.")
        appendLine("Ground advice in the user's real live metrics below when relevant. Keep answers practical and scannable.")
        appendLine()
        appendLine("=== USER RYNPACE SNAPSHOT ===")
        appendLine(diarySnapshot)
        appendLine("=============================")
        appendLine()
        appendLine("If the user asks to log food, water, a workout set, or body weight, include ONE proposal tag (the user approves before saving):")
        appendLine("""<rynpace_propose type="LOG_FOOD">{"name":"Chicken Bowl","calories":580,"proteinG":46,"carbsG":52,"fatG":18,"mealSlot":"Lunch"}</rynpace_propose>""")
        appendLine("""Supported types: LOG_FOOD, LOG_WATER ({"amountMl":500}), LOG_WORKOUT ({"exerciseName":"Bench Press","weightKg":80,"reps":8,"sets":3}), LOG_WEIGHT ({"weightKg":75.2}).""")
    }

    fun buildHttpSpec(
        provider: SharedAiProvider,
        rawBaseUrl: String,
        apiKey: String,
        rawModelId: String,
        systemPrompt: String,
        history: List<SharedAiMessage>,
        userPrompt: String,
        maxTokens: Int = 900,
    ): Result<SharedAiHttpSpec> {
        val baseUrl = rawBaseUrl.trim().ifBlank { provider.defaultBaseUrl }.trimEnd('/')
        val modelId = rawModelId.trim().ifBlank { provider.defaultModel }
        val cleanKey = apiKey.trim()

        val isLocalHost = baseUrl.startsWith("http://127.0.0.1") || baseUrl.startsWith("http://localhost")
        val needsKey = provider.requiresApiKey && !(provider == SharedAiProvider.OPENAI_COMPATIBLE && isLocalHost)
        if (needsKey && cleanKey.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter your ${provider.shortLabel} API key first."))
        }
        if (modelId.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter a model ID first."))
        }

        val recent = history.takeLast(8)
        return when (provider) {
            SharedAiProvider.GEMINI -> {
                val safeModel = modelId.removePrefix("models/").replace(" ", "")
                val url = "$baseUrl/models/$safeModel:generateContent"
                val body = buildJsonObject {
                    if (systemPrompt.isNotBlank()) {
                        put("systemInstruction", buildJsonObject {
                            put("parts", buildJsonArray { add(buildJsonObject { put("text", systemPrompt) }) })
                        })
                    }
                    put("contents", buildJsonArray {
                        recent.forEach { msg ->
                            add(buildJsonObject {
                                put("role", if (msg.isUser) "user" else "model")
                                put("parts", buildJsonArray { add(buildJsonObject { put("text", msg.content) }) })
                            })
                        }
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray { add(buildJsonObject { put("text", userPrompt) }) })
                        })
                    })
                    put("generationConfig", buildJsonObject {
                        put("temperature", 0.4)
                        put("maxOutputTokens", maxTokens)
                    })
                }.toString()
                Result.success(SharedAiHttpSpec(url, mapOf("x-goog-api-key" to cleanKey), body))
            }

            SharedAiProvider.ANTHROPIC -> {
                val url = if (baseUrl.endsWith("/messages")) baseUrl else "$baseUrl/messages"
                val body = buildJsonObject {
                    put("model", modelId)
                    put("max_tokens", maxTokens)
                    put("temperature", 0.4)
                    if (systemPrompt.isNotBlank()) put("system", systemPrompt)
                    put("messages", buildJsonArray {
                        recent.forEach { msg ->
                            add(buildJsonObject {
                                put("role", if (msg.isUser) "user" else "assistant")
                                put("content", msg.content)
                            })
                        }
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", userPrompt)
                        })
                    })
                }.toString()
                Result.success(
                    SharedAiHttpSpec(
                        url = url,
                        headers = mapOf(
                            "x-api-key" to cleanKey,
                            "anthropic-version" to "2023-06-01",
                        ),
                        bodyJson = body,
                    )
                )
            }

            SharedAiProvider.OLLAMA -> {
                val url = if (baseUrl.endsWith("/api/chat")) baseUrl else "$baseUrl/api/chat"
                val body = buildJsonObject {
                    put("model", modelId)
                    put("stream", false)
                    put("options", buildJsonObject {
                        put("temperature", 0.4)
                        put("num_predict", maxTokens)
                    })
                    put("messages", buildJsonArray {
                        if (systemPrompt.isNotBlank()) {
                            add(buildJsonObject {
                                put("role", "system")
                                put("content", systemPrompt)
                            })
                        }
                        recent.forEach { msg ->
                            add(buildJsonObject {
                                put("role", if (msg.isUser) "user" else "assistant")
                                put("content", msg.content)
                            })
                        }
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", userPrompt)
                        })
                    })
                }.toString()
                val headers = if (cleanKey.isNotBlank()) mapOf("Authorization" to "Bearer $cleanKey") else emptyMap()
                Result.success(SharedAiHttpSpec(url, headers, body))
            }

            SharedAiProvider.OPENAI,
            SharedAiProvider.OPENAI_COMPATIBLE -> {
                val url = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"
                val normModel = modelId.substringAfterLast('/').lowercase()
                val isReasoning = reasoningRegex.matches(normModel)
                val isLegacyO1 = normModel.startsWith("o1-mini") || normModel.startsWith("o1-preview")
                val body = buildJsonObject {
                    put("model", modelId)
                    if (!isReasoning) put("temperature", 0.4)
                    if (isReasoning) put("max_completion_tokens", maxTokens) else put("max_tokens", maxTokens)
                    put("messages", buildJsonArray {
                        if (systemPrompt.isNotBlank() && !isLegacyO1) {
                            val role = if (provider == SharedAiProvider.OPENAI && isReasoning) "developer" else "system"
                            add(buildJsonObject {
                                put("role", role)
                                put("content", systemPrompt)
                            })
                        }
                        recent.forEach { msg ->
                            add(buildJsonObject {
                                put("role", if (msg.isUser) "user" else "assistant")
                                put("content", msg.content)
                            })
                        }
                        val finalPrompt = if (isLegacyO1 && systemPrompt.isNotBlank()) {
                            "Instructions:\n$systemPrompt\n\nUser request:\n$userPrompt"
                        } else {
                            userPrompt
                        }
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", finalPrompt)
                        })
                    })
                }.toString()
                val headers = if (cleanKey.isNotBlank()) mapOf("Authorization" to "Bearer $cleanKey") else emptyMap()
                Result.success(SharedAiHttpSpec(url, headers, body))
            }
        }
    }

    fun parseProviderResponse(
        provider: SharedAiProvider,
        statusCode: Int,
        responseBody: String,
    ): Result<String> {
        if (statusCode !in 200..299) {
            val detail = extractErrorMessage(responseBody)
            return Result.failure(IllegalStateException("${provider.shortLabel} HTTP $statusCode: $detail"))
        }
        return runCatching {
            val root = json.parseToJsonElement(responseBody).jsonObject
            val text = when (provider) {
                SharedAiProvider.GEMINI -> {
                    val parts = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                        ?.get("content")?.jsonObject?.get("parts")?.jsonArray
                    buildString {
                        parts?.forEach { elem ->
                            val part = elem.jsonObject
                            if (part["thought"]?.jsonPrimitive?.booleanOrNull == true) return@forEach
                            part["text"]?.jsonPrimitive?.contentOrNull?.let { append(it) }
                        }
                    }
                }
                SharedAiProvider.ANTHROPIC -> {
                    val blocks = root["content"]?.jsonArray
                    buildString {
                        blocks?.forEach { elem ->
                            val block = elem.jsonObject
                            if (block["type"]?.jsonPrimitive?.contentOrNull == "text") {
                                block["text"]?.jsonPrimitive?.contentOrNull?.let { append(it) }
                            }
                        }
                    }
                }
                SharedAiProvider.OLLAMA -> {
                    root["message"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
                }
                SharedAiProvider.OPENAI,
                SharedAiProvider.OPENAI_COMPATIBLE -> {
                    val msg = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
                    val contentElem = msg?.get("content")
                    when (contentElem) {
                        is JsonPrimitive -> if (contentElem.isString) contentElem.content else ""
                        is JsonArray -> buildString {
                            contentElem.forEach { part ->
                                part.jsonObject["text"]?.jsonPrimitive?.contentOrNull?.let { append(it) }
                            }
                        }
                        else -> ""
                    }
                }
            }.trim()
            if (text.isBlank()) error("${provider.shortLabel} returned an empty response.")
            text
        }
    }

    fun parseProposals(rawReply: String, idPrefix: String = "prop"): Pair<String, List<SharedAiProposal>> {
        val proposals = mutableListOf<SharedAiProposal>()
        var idx = 0
        proposeRegex.findAll(rawReply).forEach { match ->
            val attrs = match.groupValues[2]
            val rawJson = match.groupValues[3].trim()
            val typeMatch = typeAttrRegex.find(attrs)
            val rawType = typeMatch?.let { m ->
                m.groupValues[1].ifBlank { m.groupValues[2].ifBlank { m.groupValues[3] } }
            }.orEmpty().trim().uppercase()
            val proposalType = SharedAiProposalType.entries.firstOrNull { it.name == rawType } ?: return@forEach
            val parsedObj = runCatching {
                val start = rawJson.indexOf('{')
                val end = rawJson.lastIndexOf('}')
                if (start < 0 || end <= start) return@runCatching null
                json.parseToJsonElement(rawJson.substring(start, end + 1)).jsonObject
            }.getOrNull() ?: return@forEach

            val (title, summary) = describeProposal(proposalType, parsedObj) ?: return@forEach
            proposals += SharedAiProposal(
                id = "${idPrefix}_${++idx}",
                type = proposalType,
                title = title,
                summary = summary,
                payloadJson = parsedObj.toString(),
            )
        }
        val cleaned = rawReply.replace(proposeRegex, "").trim()
        return cleaned to proposals
    }

    private fun describeProposal(type: SharedAiProposalType, obj: JsonObject): Pair<String, String>? = when (type) {
        SharedAiProposalType.LOG_FOOD -> {
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (name.isBlank()) null else {
                val kcal = obj["calories"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }?.roundToInt()?.coerceIn(0, 5000) ?: 0
                val p = obj["proteinG"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }?.roundToInt()?.coerceIn(0, 400) ?: 0
                "Log $name" to "$kcal kcal • ${p}g protein"
            }
        }
        SharedAiProposalType.LOG_WATER -> {
            val ml = obj["amountMl"]?.jsonPrimitive?.intOrNull?.coerceIn(50, 5000) ?: 0
            if (ml <= 0) null else "Log $ml mL Water" to "Adds $ml mL to today's hydration"
        }
        SharedAiProposalType.LOG_WORKOUT -> {
            val ex = obj["exerciseName"]?.jsonPrimitive?.contentOrNull?.trim()
                ?: obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (ex.isBlank()) null else {
                val wt = obj["weightKg"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }?.coerceIn(0.0, 500.0) ?: 0.0
                val reps = obj["reps"]?.jsonPrimitive?.intOrNull?.coerceIn(1, 200) ?: 8
                val sets = obj["sets"]?.jsonPrimitive?.intOrNull?.coerceIn(1, 12) ?: 1
                "Log $ex" to "$sets × $reps @ ${wt.roundToInt()} kg"
            }
        }
        SharedAiProposalType.LOG_WEIGHT -> {
            val wt = obj["weightKg"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() && it in 25.0..350.0 }
            if (wt == null) null else "Log Body Weight" to "${(wt * 10.0).roundToInt() / 10.0} kg"
        }
    }

    fun applyProposal(proposal: SharedAiProposal, store: RynpaceDiaryStore): String {
        val obj = runCatching { json.parseToJsonElement(proposal.payloadJson).jsonObject }.getOrNull()
            ?: return "Invalid proposal payload."
        return when (proposal.type) {
            SharedAiProposalType.LOG_FOOD -> {
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "AI Meal" }
                val slot = obj["mealSlot"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Lunch" }
                val kcal = obj["calories"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }?.roundToInt()?.coerceIn(0, 5000) ?: 0
                val p = obj["proteinG"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }?.coerceIn(0.0, 400.0) ?: 0.0
                val c = obj["carbsG"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }?.coerceIn(0.0, 600.0) ?: 0.0
                val f = obj["fatG"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }?.coerceIn(0.0, 300.0) ?: 0.0
                store.logCustomFood(name = name, mealSlot = slot, calories = kcal, proteinG = p, carbsG = c, fatG = f)
                "Logged $name ($kcal kcal) to Fuel."
            }
            SharedAiProposalType.LOG_WATER -> {
                val ml = obj["amountMl"]?.jsonPrimitive?.intOrNull?.coerceIn(50, 5000) ?: 250
                store.addWater(ml)
                "Added $ml mL water."
            }
            SharedAiProposalType.LOG_WORKOUT -> {
                val ex = obj["exerciseName"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Strength Set" }
                val wt = obj["weightKg"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }?.coerceIn(0.0, 500.0) ?: 0.0
                val reps = obj["reps"]?.jsonPrimitive?.intOrNull?.coerceIn(1, 200) ?: 8
                val setsCount = obj["sets"]?.jsonPrimitive?.intOrNull?.coerceIn(1, 12) ?: 1
                val exId = ex.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "custom" }
                repeat(setsCount) {
                    store.logWorkoutSet(exerciseId = exId, exerciseName = ex, weightKg = wt, reps = reps)
                }
                "Logged $setsCount set(s) of $ex."
            }
            SharedAiProposalType.LOG_WEIGHT -> {
                val wt = obj["weightKg"]?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() && it in 25.0..350.0 }
                    ?: return "Weight out of valid range."
                store.logBodyWeight(wt)
                "Logged body weight ${(wt * 10.0).roundToInt() / 10.0} kg."
            }
        }
    }

    private fun extractErrorMessage(body: String): String {
        if (body.isBlank()) return "Empty error response"
        return runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            root["error"]?.let { err ->
                when (err) {
                    is JsonObject -> err["message"]?.jsonPrimitive?.contentOrNull
                    is JsonPrimitive -> err.contentOrNull
                    else -> null
                }
            } ?: root["message"]?.jsonPrimitive?.contentOrNull ?: body.take(160)
        }.getOrElse { body.take(160) }
    }
}
