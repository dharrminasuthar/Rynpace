package app.rynpace.github.data.ai

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

enum class AiProposalChannel {
    COACH_DIRECT,
    SUBSCRIPTION_IMPORT
}

/**
 * Explicit per-channel policy options governing which AI action tags, fallbacks,
 * and limits are permitted when parsing model output.
 */
data class AiProposalChannelOptions(
    val channel: AiProposalChannel,
    val defaultSourceLabel: String,
    val allowedWriteTypes: Set<PendingWriteActionType>,
    val allowExternalMcpCalls: Boolean,
    val allowFencedJsonFallback: Boolean,
    val maxInputChars: Int = DEFAULT_MAX_INPUT_CHARS,
    val maxProposals: Int = DEFAULT_MAX_PROPOSALS
) {
    companion object {
        const val DEFAULT_MAX_INPUT_CHARS = 24_000
        const val DEFAULT_MAX_PROPOSALS = 12

        val STANDARD_WRITE_TYPES: Set<PendingWriteActionType> = setOf(
            PendingWriteActionType.LOG_FOOD,
            PendingWriteActionType.LOG_WATER,
            PendingWriteActionType.LOG_WORKOUT,
            PendingWriteActionType.LOG_WEIGHT,
            PendingWriteActionType.SAVE_ROUTINE,
            PendingWriteActionType.APPLY_WEEKLY_SPLIT,
            PendingWriteActionType.ADD_GROCERY_ITEMS
        )

        val COACH_DEFAULT = AiProposalChannelOptions(
            channel = AiProposalChannel.COACH_DIRECT,
            defaultSourceLabel = "AI Coach",
            allowedWriteTypes = STANDARD_WRITE_TYPES,
            allowExternalMcpCalls = true,
            allowFencedJsonFallback = false
        )

        val SUBSCRIPTION_DEFAULT = AiProposalChannelOptions(
            channel = AiProposalChannel.SUBSCRIPTION_IMPORT,
            defaultSourceLabel = "Subscribed AI",
            allowedWriteTypes = STANDARD_WRITE_TYPES,
            allowExternalMcpCalls = false,
            allowFencedJsonFallback = true
        )
    }
}

data class ParsedAiWriteProposal(
    val actionType: PendingWriteActionType,
    val title: String,
    val summary: String,
    val payloadJson: String,
    val deduplicationKey: String
)

data class ParsedExternalMcpCall(
    val serverName: String,
    val toolName: String,
    val argumentsJson: String,
    val deduplicationKey: String
)

data class AiProposalParseError(
    val tagName: String,
    val rawType: String,
    val reason: String
)

data class AiProposalParseResult(
    val cleanedText: String,
    val writeProposals: List<ParsedAiWriteProposal>,
    val externalMcpCalls: List<ParsedExternalMcpCall>,
    val errors: List<AiProposalParseError>,
    val skippedCount: Int
)

/**
 * Unified, pure, typed parser for AI action proposals across both direct AI Coach replies
 * and external Subscription AI imports (ChatGPT / Claude / Gemini).
 *
 * Guarantees:
 * - Zero database or network side effects during parsing (all mutations stay gated behind
 *   [AgentApprovalCoordinator] user approval).
 * - Tolerant attribute parsing (case-insensitive tag/attribute names, arbitrary whitespace,
 *   single or double quotes, order-independent `<mcp_call>` attributes).
 * - Strict payload sanitization (numeric clamping, string length bounds, valid `YYYY-MM-DD`
 *   dates, stripping embedded `"groceries"` from `LOG_FOOD`).
 * - Deterministic SHA-256 deduplication keys so repeated or duplicate action blocks never
 *   enqueue duplicate pending writes.
 */
object AiActionProposalParser {

    private val proposeTagRegex = Regex(
        """<(rynpace_propose|coremetric_propose)\b([^>]*)>(.*?)</\1\s*>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    private val mcpCallTagRegex = Regex(
        """<mcp_call\b([^>]*)>(.*?)</mcp_call\s*>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    private val attributeRegex = Regex(
        """([A-Za-z_][A-Za-z0-9_-]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))"""
    )

    private val fencedJsonRegex = Regex(
        """```(?:json)?\s*(\{.*?\})\s*```""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    private val dateKeyRegex = Regex("""\d{4}-\d{2}-\d{2}""")

    fun parse(
        rawText: String,
        options: AiProposalChannelOptions
    ): AiProposalParseResult {
        val bounded = rawText.trim().take(options.maxInputChars.coerceAtLeast(1))
        if (bounded.isBlank()) {
            return AiProposalParseResult(
                cleanedText = "",
                writeProposals = emptyList(),
                externalMcpCalls = emptyList(),
                errors = emptyList(),
                skippedCount = 0
            )
        }

        val writeProposals = mutableListOf<ParsedAiWriteProposal>()
        val seenWriteKeys = LinkedHashSet<String>()
        val mcpCalls = mutableListOf<ParsedExternalMcpCall>()
        val seenMcpKeys = LinkedHashSet<String>()
        val errors = mutableListOf<AiProposalParseError>()
        var skipped = 0

        // 1. Parse <mcp_call ...> blocks
        mcpCallTagRegex.findAll(bounded).forEach { match ->
            val attrs = parseAttributes(match.groupValues[1])
            val serverName = attrs["server"].orEmpty().trim()
            val toolName = attrs["tool"].orEmpty().trim()
            val rawBody = match.groupValues[2].trim()

            if (!options.allowExternalMcpCalls) {
                skipped++
                errors += AiProposalParseError(
                    tagName = "mcp_call",
                    rawType = "$serverName::$toolName",
                    reason = "External MCP tool calls are not allowed in ${options.channel.name}."
                )
                return@forEach
            }
            if (mcpCalls.size >= options.maxProposals) {
                skipped++
                errors += AiProposalParseError(
                    tagName = "mcp_call",
                    rawType = "$serverName::$toolName",
                    reason = "Exceeded maximum proposals per reply (${options.maxProposals})."
                )
                return@forEach
            }
            if (toolName.isBlank()) {
                skipped++
                errors += AiProposalParseError(
                    tagName = "mcp_call",
                    rawType = serverName,
                    reason = "Missing required 'tool' attribute on <mcp_call>."
                )
                return@forEach
            }

            val parsedArgs: JSONObject? = if (rawBody.isBlank()) {
                JSONObject()
            } else {
                extractJsonObjectOrNull(rawBody)
            }
            if (parsedArgs == null) {
                skipped++
                errors += AiProposalParseError(
                    tagName = "mcp_call",
                    rawType = "$serverName::$toolName",
                    reason = "Malformed JSON arguments in <mcp_call>."
                )
                return@forEach
            }

            val normalizedArgs = parsedArgs.toString()
            val dedupKey = computeDeduplicationKey(
                "MCP_CALL",
                comparisonJson(JSONArray().put(serverName.lowercase()).put(toolName.lowercase()).put(parsedArgs))
            )
            if (seenMcpKeys.add(dedupKey)) {
                mcpCalls += ParsedExternalMcpCall(
                    serverName = serverName,
                    toolName = toolName,
                    argumentsJson = normalizedArgs,
                    deduplicationKey = dedupKey
                )
            }
        }

        // 2. Parse <rynpace_propose ...> (and legacy <coremetric_propose ...>) blocks
        proposeTagRegex.findAll(bounded).forEach { match ->
            val matchedTag = match.groupValues[1].lowercase()
            val attrs = parseAttributes(match.groupValues[2])
            val rawType = attrs["type"].orEmpty().trim()
            val rawBody = match.groupValues[3].trim()

            if (writeProposals.size >= options.maxProposals) {
                skipped++
                errors += AiProposalParseError(
                    tagName = matchedTag,
                    rawType = rawType,
                    reason = "Exceeded maximum proposals per reply (${options.maxProposals})."
                )
                return@forEach
            }

            val actionType = runCatching {
                PendingWriteActionType.valueOf(rawType.uppercase())
            }.getOrNull()

            if (actionType == null || actionType !in options.allowedWriteTypes) {
                skipped++
                errors += AiProposalParseError(
                    tagName = matchedTag,
                    rawType = rawType,
                    reason = if (actionType == null) {
                        "Unknown action type '$rawType'."
                    } else {
                        "Action type '${actionType.name}' is not allowed for ${options.channel.name}."
                    }
                )
                return@forEach
            }

            val rawJson = extractJsonObjectOrNull(rawBody)
            if (rawJson == null) {
                skipped++
                errors += AiProposalParseError(
                    tagName = matchedTag,
                    rawType = actionType.name,
                    reason = "Malformed or missing JSON object payload."
                )
                return@forEach
            }

            val sanitized = sanitizeWritePayload(actionType, rawJson, options.defaultSourceLabel)
            if (sanitized == null) {
                skipped++
                errors += AiProposalParseError(
                    tagName = matchedTag,
                    rawType = actionType.name,
                    reason = "Payload failed schema validation for ${actionType.name}."
                )
                return@forEach
            }

            val payloadString = sanitized.toString()
            val dedupKey = computeDeduplicationKey(actionType.name, comparisonJson(sanitized))
            if (seenWriteKeys.add(dedupKey)) {
                val (title, summary) = LocalMcpRestBridgeServer.describeWriteRequest(actionType, sanitized)
                writeProposals += ParsedAiWriteProposal(
                    actionType = actionType,
                    title = title.take(100),
                    summary = summary.take(160),
                    payloadJson = payloadString,
                    deduplicationKey = dedupKey
                )
            }
        }

        // 3. Optional fenced JSON fallback (Subscription channel only, when no explicit propose tags matched)
        val matchedFenceBlocks = mutableListOf<String>()
        if (options.allowFencedJsonFallback && writeProposals.isEmpty()) {
            fencedJsonRegex.findAll(bounded).forEach { match ->
                if (writeProposals.size >= options.maxProposals) return@forEach
                val obj = extractJsonObjectOrNull(match.groupValues[1]) ?: return@forEach
                val inferred = inferActionFromJson(obj) ?: return@forEach
                val (actionType, rawPayload) = inferred
                if (actionType !in options.allowedWriteTypes) {
                    skipped++
                    errors += AiProposalParseError(
                        tagName = "json_fence",
                        rawType = actionType.name,
                        reason = "Action type '${actionType.name}' is not allowed for ${options.channel.name}."
                    )
                    return@forEach
                }
                val sanitized = sanitizeWritePayload(actionType, rawPayload, options.defaultSourceLabel)
                if (sanitized != null) {
                    val payloadString = sanitized.toString()
                    val dedupKey = computeDeduplicationKey(actionType.name, comparisonJson(sanitized))
                    if (seenWriteKeys.add(dedupKey)) {
                        val (title, summary) = LocalMcpRestBridgeServer.describeWriteRequest(actionType, sanitized)
                        writeProposals += ParsedAiWriteProposal(
                            actionType = actionType,
                            title = title.take(100),
                            summary = summary.take(160),
                            payloadJson = payloadString,
                            deduplicationKey = dedupKey
                        )
                    }
                    matchedFenceBlocks += match.value
                } else {
                    skipped++
                    errors += AiProposalParseError(
                        tagName = "json_fence",
                        rawType = actionType.name,
                        reason = "Inferred fenced JSON failed schema validation."
                    )
                }
            }
        }

        var stripped = bounded
            .replace(proposeTagRegex, "")
            .replace(mcpCallTagRegex, "")
        matchedFenceBlocks.forEach { block ->
            stripped = stripped.replace(block, "")
        }

        return AiProposalParseResult(
            cleanedText = stripped.trim(),
            writeProposals = writeProposals,
            externalMcpCalls = mcpCalls,
            errors = errors,
            skippedCount = skipped
        )
    }

    internal fun parseAttributes(attrString: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        attributeRegex.findAll(attrString).forEach { m ->
            val key = m.groupValues[1].trim().lowercase()
            val value = when {
                m.groups[2] != null -> m.groupValues[2]
                m.groups[3] != null -> m.groupValues[3]
                else -> m.groupValues[4]
            }
            result[key] = value
        }
        return result
    }

    internal fun extractJsonObjectOrNull(raw: String): JSONObject? {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { JSONObject(trimmed.substring(start, end + 1)) }.getOrNull()
    }

    private fun inferActionFromJson(obj: JSONObject): Pair<PendingWriteActionType, JSONObject>? {
        val explicitType = obj.optString("type").trim().uppercase()
        if (explicitType.isNotBlank()) {
            val action = runCatching { PendingWriteActionType.valueOf(explicitType) }.getOrNull()
            if (action != null) {
                val payload = obj.optJSONObject("payload") ?: obj
                return action to payload
            }
        }
        return when {
            obj.has("days") && obj.optJSONArray("days") != null ->
                PendingWriteActionType.APPLY_WEEKLY_SPLIT to obj
            obj.has("sets") && obj.optJSONArray("sets") != null ->
                PendingWriteActionType.LOG_WORKOUT to obj
            obj.has("exercises") && obj.optJSONArray("exercises") != null && obj.has("name") ->
                PendingWriteActionType.SAVE_ROUTINE to obj
            obj.has("amountMl") ->
                PendingWriteActionType.LOG_WATER to obj
            obj.has("weightKg") && !obj.has("calories") ->
                PendingWriteActionType.LOG_WEIGHT to obj
            obj.has("items") || (obj.has("name") && obj.has("calories")) ->
                PendingWriteActionType.LOG_FOOD to obj
            else -> null
        }
    }

    internal fun sanitizeWritePayload(
        actionType: PendingWriteActionType,
        raw: JSONObject,
        defaultSourceLabel: String
    ): JSONObject? = when (actionType) {
        PendingWriteActionType.LOG_FOOD -> {
            val items = raw.optJSONArray("items")
            if (items != null && items.length() > 0) {
                val cleanItems = JSONArray()
                for (i in 0 until minOf(items.length(), 15)) {
                    val o = items.optJSONObject(i) ?: continue
                    val name = o.optString("name").trim().take(80)
                    if (name.isBlank()) continue
                    cleanItems.put(
                        JSONObject()
                            .put("name", name)
                            .put("brand", o.optString("brand", defaultSourceLabel).trim().take(40))
                            .put("servingGrams", o.optDouble("servingGrams", 150.0).coerceFiniteIn(1.0, 5000.0, 150.0))
                            .put("calories", o.optDouble("calories", 0.0).coerceFiniteIn(0.0, 5000.0, 0.0))
                            .put("proteinG", o.optDouble("proteinG", 0.0).coerceFiniteIn(0.0, 400.0, 0.0))
                            .put("carbsG", o.optDouble("carbsG", 0.0).coerceFiniteIn(0.0, 600.0, 0.0))
                            .put("fatG", o.optDouble("fatG", 0.0).coerceFiniteIn(0.0, 300.0, 0.0))
                            .put("fiberG", o.optDouble("fiberG", 0.0).coerceFiniteIn(0.0, 150.0, 0.0))
                            .put("sugarG", o.optDouble("sugarG", 0.0).coerceFiniteIn(0.0, 300.0, 0.0))
                            .put("sodiumMg", o.optDouble("sodiumMg", 0.0).coerceFiniteIn(0.0, 10000.0, 0.0))
                            .put("mealSlot", o.optString("mealSlot", "LUNCH").trim().uppercase().take(16))
                    )
                }
                if (cleanItems.length() == 0) {
                    null
                } else {
                    JSONObject()
                        .put("items", cleanItems)
                        .applyValidDateKey(raw)
                }
            } else {
                val name = raw.optString("name").trim().take(80)
                if (name.isBlank()) {
                    null
                } else {
                    JSONObject()
                        .put("name", name)
                        .put("brand", raw.optString("brand", defaultSourceLabel).trim().take(40))
                        .put("servingGrams", raw.optDouble("servingGrams", 150.0).coerceFiniteIn(1.0, 5000.0, 150.0))
                        .put("calories", raw.optDouble("calories", 0.0).coerceFiniteIn(0.0, 5000.0, 0.0))
                        .put("proteinG", raw.optDouble("proteinG", 0.0).coerceFiniteIn(0.0, 400.0, 0.0))
                        .put("carbsG", raw.optDouble("carbsG", 0.0).coerceFiniteIn(0.0, 600.0, 0.0))
                        .put("fatG", raw.optDouble("fatG", 0.0).coerceFiniteIn(0.0, 300.0, 0.0))
                        .put("fiberG", raw.optDouble("fiberG", 0.0).coerceFiniteIn(0.0, 150.0, 0.0))
                        .put("sugarG", raw.optDouble("sugarG", 0.0).coerceFiniteIn(0.0, 300.0, 0.0))
                        .put("sodiumMg", raw.optDouble("sodiumMg", 0.0).coerceFiniteIn(0.0, 10000.0, 0.0))
                        .put("mealSlot", raw.optString("mealSlot", "LUNCH").trim().uppercase().take(16))
                        .applyValidDateKey(raw)
                }
            }
        }

        PendingWriteActionType.LOG_WATER -> {
            val amount = raw.optInt("amountMl", 0)
            if (amount <= 0) {
                null
            } else {
                JSONObject()
                    .put("amountMl", amount.coerceIn(50, 5000))
                    .applyValidDateKey(raw)
            }
        }

        PendingWriteActionType.LOG_WEIGHT -> {
            val weight = raw.optDouble("weightKg", Double.NaN)
            val bf = raw.optDouble("bodyFatPct", Double.NaN)
            if ((!weight.isFinite() || weight.isNaN()) && (!bf.isFinite() || bf.isNaN())) {
                null
            } else {
                JSONObject().apply {
                    if (weight.isFinite()) put("weightKg", weight.coerceIn(25.0, 350.0))
                    if (bf.isFinite()) put("bodyFatPct", bf.coerceIn(3.0, 65.0))
                    put("notes", raw.optString("notes", "Logged via $defaultSourceLabel").trim().take(120))
                    applyValidDateKey(raw)
                }
            }
        }

        PendingWriteActionType.LOG_WORKOUT -> {
            val sets = raw.optJSONArray("sets") ?: return null
            val cleanSets = JSONArray()
            for (i in 0 until minOf(sets.length(), 40)) {
                val s = sets.optJSONObject(i) ?: continue
                val exName = s.optString("exerciseName", s.optString("name")).trim().take(70)
                if (exName.isBlank()) continue
                cleanSets.put(
                    JSONObject()
                        .put("exerciseName", exName)
                        .put("muscleGroup", s.optString("muscleGroup", "Full Body").trim().take(32))
                        .put("weightKg", s.optDouble("weightKg", 0.0).coerceFiniteIn(0.0, 500.0, 0.0))
                        .put("reps", s.optInt("reps", 8).coerceIn(1, 200))
                        .put("setType", s.optString("setType", "NORMAL").trim().uppercase().take(16))
                )
            }
            if (cleanSets.length() == 0) {
                null
            } else {
                JSONObject()
                    .put("title", raw.optString("title", "AI Workout").trim().ifBlank { "AI Workout" }.take(70))
                    .put("durationMinutes", raw.optInt("durationMinutes", 45).coerceIn(5, 240))
                    .put("notes", raw.optString("notes", "Logged via $defaultSourceLabel").trim().take(140))
                    .put("sets", cleanSets)
                    .applyValidDateKey(raw)
            }
        }

        PendingWriteActionType.SAVE_ROUTINE -> {
            val name = raw.optString("name").trim().take(60)
            val exercises = raw.optJSONArray("exercises") ?: return null
            if (name.isBlank() || exercises.length() == 0) return null
            val cleanEx = JSONArray()
            for (i in 0 until minOf(exercises.length(), 20)) {
                val ex = exercises.optJSONObject(i) ?: continue
                val exName = ex.optString("name").trim().take(60)
                if (exName.isBlank()) continue
                cleanEx.put(
                    JSONObject()
                        .put("name", exName)
                        .put("muscleGroup", ex.optString("muscleGroup", "Full Body").trim().take(32))
                        .put("targetSets", ex.optInt("targetSets", 3).coerceIn(1, 12))
                )
            }
            if (cleanEx.length() == 0) {
                null
            } else {
                JSONObject()
                    .put("name", name)
                    .put("splitTag", raw.optString("splitTag", "Custom").trim().take(24))
                    .put("exercises", cleanEx)
            }
        }

        PendingWriteActionType.APPLY_WEEKLY_SPLIT -> {
            val days = raw.optJSONArray("days") ?: return null
            if (days.length() == 0) return null
            val cleanDays = JSONArray()
            for (i in 0 until minOf(days.length(), 7)) {
                val d = days.optJSONObject(i) ?: continue
                val dow = normalizeDayOfWeekKey(d.optString("dayOfWeek")) ?: continue
                val isRest = d.optBoolean("isRestDay", false)
                val routineName = d.optString("routineName", if (isRest) "Rest" else "Workout").trim().take(50)
                val exArr = JSONArray()
                val rawEx = d.optJSONArray("exercises")
                if (!isRest && rawEx != null) {
                    for (j in 0 until minOf(rawEx.length(), 12)) {
                        val ex = rawEx.optJSONObject(j) ?: continue
                        val exName = ex.optString("name").trim().take(60)
                        if (exName.isNotBlank()) {
                            exArr.put(
                                JSONObject()
                                    .put("name", exName)
                                    .put("muscleGroup", ex.optString("muscleGroup", "Full Body").trim().take(32))
                                    .put("targetSets", ex.optInt("targetSets", 3).coerceIn(1, 10))
                            )
                        }
                    }
                }
                cleanDays.put(
                    JSONObject()
                        .put("dayOfWeek", dow)
                        .put("routineName", routineName)
                        .put("splitTag", d.optString("splitTag", "AI Split").trim().take(24))
                        .put("isRestDay", isRest)
                        .put("exercises", exArr)
                )
            }
            if (cleanDays.length() == 0) {
                null
            } else {
                JSONObject().put("days", cleanDays)
            }
        }

        PendingWriteActionType.ADD_GROCERY_ITEMS -> {
            val rawItems = raw.optJSONArray("items") ?: raw.optJSONArray("groceries") ?: return null
            val cleanItems = JSONArray()
            for (i in 0 until minOf(rawItems.length(), 40)) {
                val entry = rawItems.opt(i)
                val name = when (entry) {
                    is JSONObject -> entry.optString("name").trim().take(70)
                    is String -> entry.trim().take(70)
                    else -> ""
                }
                if (name.length >= 2) cleanItems.put(name)
            }
            if (cleanItems.length() == 0) {
                null
            } else {
                JSONObject()
                    .put("items", cleanItems)
                    .put("quantityLabel", raw.optString("quantityLabel", defaultSourceLabel).trim().take(40))
                    .put("sourceLabel", defaultSourceLabel)
            }
        }

        PendingWriteActionType.EXTERNAL_MCP_TOOL -> null
    }

    /**
     * Normalizes full or abbreviated weekday names ("Monday", "MON", "tues", "Thu")
     * to the canonical 3-letter keys expected by WeeklySplitScheduleCodec ("Mon".."Sun").
     */
    fun normalizeDayOfWeekKey(raw: String): String? {
        val cleaned = raw.trim().lowercase().trimEnd('.')
        return when {
            cleaned.startsWith("mon") -> "Mon"
            cleaned.startsWith("tue") -> "Tue"
            cleaned.startsWith("wed") -> "Wed"
            cleaned.startsWith("thu") -> "Thu"
            cleaned.startsWith("fri") -> "Fri"
            cleaned.startsWith("sat") -> "Sat"
            cleaned.startsWith("sun") -> "Sun"
            else -> null
        }
    }

    private fun Double.coerceFiniteIn(minVal: Double, maxVal: Double, fallback: Double): Double {
        return if (this.isFinite()) this.coerceIn(minVal, maxVal) else fallback
    }

    private fun JSONObject.applyValidDateKey(raw: JSONObject): JSONObject {
        val dateKey = raw.optString("dateKey").trim()
        if (dateKeyRegex.matches(dateKey)) {
            put("dateKey", dateKey)
        }
        return this
    }

    // Compare objects independent of insertion order. Keep the reviewed payload untouched.
    private fun comparisonJson(value: Any?): String = when (value) {
        is JSONObject -> value.keys().asSequence().sorted().joinToString(",", "{", "}") { key ->
            JSONObject.quote(key) + ":" + comparisonJson(value.get(key))
        }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { comparisonJson(value.get(it)) }
        is String -> JSONObject.quote(value)
        else -> value.toString()
    }

    internal fun computeDeduplicationKey(kind: String, normalizedPayload: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$kind|$normalizedPayload".toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
