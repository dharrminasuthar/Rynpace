package app.rynpace.github.data.ai

import app.rynpace.github.data.platform.SecureClipboardHelper
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import org.json.JSONArray
import org.json.JSONObject

enum class SubscribedAiApp(
    val displayName: String,
    val planBadge: String,
    val packageName: String,
    val webUrl: String,
    val connectorTitle: String,
    val connectorSummary: String,
    val supportsDirectRemoteConnector: Boolean
) {
    CHATGPT(
        displayName = "ChatGPT",
        planBadge = "Plus / Pro",
        packageName = "com.openai.chatgpt",
        webUrl = "https://chatgpt.com",
        connectorTitle = "ChatGPT Custom GPT Action & MCP",
        connectorSummary = "Where supported, configure a remote endpoint in ChatGPT. API access and account requirements vary.",
        supportsDirectRemoteConnector = true
    ),
    CLAUDE(
        displayName = "Claude",
        planBadge = "Pro / Max",
        packageName = "com.anthropic.claude",
        webUrl = "https://claude.ai",
        connectorTitle = "Claude Remote MCP Connector",
        connectorSummary = "Add your Rynpace MCP URL inside Claude Settings → Connectors so Claude reads your workouts & meals directly.",
        supportsDirectRemoteConnector = true
    ),
    GEMINI(
        displayName = "Gemini",
        planBadge = "Advanced / Pro",
        packageName = "com.google.android.apps.bard",
        webUrl = "https://gemini.google.com",
        connectorTitle = "Gemini custom Gem and manual sharing",
        connectorSummary = "Review the prompt, then share it with Gemini. Import the reply to review suggested logs.",
        supportsDirectRemoteConnector = false
    )
}

data class SubscriptionPromptTemplate(
    val id: String,
    val shortLabel: String,
    val prompt: String
)

data class ParsedSubscriptionProposal(
    val actionType: PendingWriteActionType,
    val title: String,
    val summary: String,
    val payloadJson: String
)

data class ParsedSubscriptionReply(
    val cleanedText: String,
    val proposals: List<ParsedSubscriptionProposal>,
    val skippedCount: Int = 0
)

enum class AppLaunchOutcome(val label: String) {
    SHARED_TO_NATIVE_APP("Shared the reviewed prompt with the selected app."),
    OPENED_NATIVE_APP_CLIPBOARD("Prompt copied! Opened native app—tap Paste to send."),
    OPENED_WEB_FALLBACK("Prompt copied. Paste it in the browser to send it."),
    COPIED_ONLY("Prompt copied to clipboard. Paste it into your AI app."),
    COPY_FAILED("Could not copy the prompt. Check clipboard access and try again.")
}

/**
 * Builds a reviewable prompt locally. The selected assistant processes what the user
 * shares. Imported suggestions become proposals until the user approves each change.
 */
object SubscriptionAiBridge {

    private const val MAX_IMPORT_CHARS = 40_000
    private const val MAX_PROPOSALS_PER_IMPORT = 10

    val quickTemplates: List<SubscriptionPromptTemplate> = listOf(
        SubscriptionPromptTemplate(
            id = "log_meal",
            shortLabel = "Log a Meal",
            prompt = "Estimate the macros for what I just ate and output a Rynpace LOG_FOOD proposal block: "
        ),
        SubscriptionPromptTemplate(
            id = "hit_protein",
            shortLabel = "Hit Protein Goal",
            prompt = "Look at my remaining calories and protein for today and suggest 2 quick high-protein meal ideas, plus a LOG_FOOD block for the best one."
        ),
        SubscriptionPromptTemplate(
            id = "log_workout",
            shortLabel = "Log Workout",
            prompt = "Convert my workout notes below into a structured Rynpace LOG_WORKOUT proposal block: "
        ),
        SubscriptionPromptTemplate(
            id = "today_training",
            shortLabel = "What to Train?",
            prompt = "Based on my muscle recovery percentages and recent workouts, what should I train today? Include a SAVE_ROUTINE proposal block if you recommend a session."
        ),
        SubscriptionPromptTemplate(
            id = "weekly_split",
            shortLabel = "Weekly Split",
            prompt = "Build a 4-day hypertrophy weekly split matched to my recovery and goals, and include an APPLY_WEEKLY_SPLIT proposal block."
        )
    )

    fun buildHandoffPrompt(
        app: SubscribedAiApp,
        liveFitnessSnapshot: String,
        userRequest: String
    ): String {
        val cleanRequest = userRequest.trim().ifBlank {
            "Review my live Rynpace snapshot below and tell me the best next move for my nutrition and training today."
        }
        return buildString {
            appendLine("You are my Rynpace Fitness & Nutrition Coach inside ${app.displayName}.")
            appendLine("Use my live on-device snapshot below to give concise, actionable coaching.")
            appendLine()
            appendLine("=== MY LIVE RYNPACE SNAPSHOT ===")
            appendLine(liveFitnessSnapshot.trim().ifBlank { "No logs recorded yet today." })
            appendLine("===================================")
            appendLine()
            appendLine("MY REQUEST:")
            appendLine(cleanRequest)
            appendLine()
            appendLine("IMPORTANT — IF YOU SUGGEST LOGGING FOOD, WATER, A WORKOUT, BODY WEIGHT, A ROUTINE, OR A WEEKLY SPLIT:")
            appendLine("Include one or more Rynpace action blocks at the end of your reply using this exact tag format so I can Share or Paste your reply straight back into Rynpace for 1-tap approval:")
            appendLine("""<rynpace_propose type="LOG_FOOD">{"name":"Chicken Rice Bowl","calories":580,"proteinG":46,"carbsG":54,"fatG":16,"servingGrams":350,"mealSlot":"LUNCH"}</rynpace_propose>""")
            appendLine("""Supported types: LOG_FOOD, LOG_WATER ({"amountMl":500}), LOG_WORKOUT ({"title":"Upper Push","durationMinutes":45,"sets":[{"exerciseName":"Bench Press","muscleGroup":"Chest","weightKg":80,"reps":8}]}), LOG_WEIGHT ({"weightKg":75.2}), SAVE_ROUTINE ({"name":"Push A","splitTag":"PPL","exercises":[{"name":"Bench Press","muscleGroup":"Chest","targetSets":4}]}), APPLY_WEEKLY_SPLIT ({"days":[{"dayOfWeek":"Mon","routineName":"Upper A","splitTag":"UL","isRestDay":false,"exercises":[{"name":"Bench Press","muscleGroup":"Chest","targetSets":4}]}]}).""")
        }.trim()
    }

    /**
     * Parses untrusted text shared or pasted back from ChatGPT, Claude, or Gemini into
     * validated, sanitized CoreMetric approval proposals via the unified [AiActionProposalParser].
     * Never writes to Room directly.
     */
    fun parseExternalReply(rawText: String): ParsedSubscriptionReply {
        val bounded = rawText.trim().take(MAX_IMPORT_CHARS)
        if (bounded.isBlank()) {
            return ParsedSubscriptionReply(cleanedText = "", proposals = emptyList(), skippedCount = 0)
        }

        val result = AiActionProposalParser.parse(
            rawText = bounded,
            options = AiProposalChannelOptions.SUBSCRIPTION_DEFAULT.copy(
                maxInputChars = MAX_IMPORT_CHARS,
                maxProposals = MAX_PROPOSALS_PER_IMPORT
            )
        )

        val proposals = result.writeProposals.map { prop ->
            ParsedSubscriptionProposal(
                actionType = prop.actionType,
                title = prop.title,
                summary = prop.summary,
                payloadJson = prop.payloadJson
            )
        }

        val cleanedText = result.cleanedText.ifBlank {
            if (proposals.isNotEmpty()) {
                "Imported ${proposals.size} action(s) from your subscribed AI. Review and tap Approve below."
            } else {
                bounded
            }
        }

        return ParsedSubscriptionReply(
            cleanedText = cleanedText,
            proposals = proposals,
            skippedCount = result.skippedCount
        )
    }

    /** Send only the reviewed prompt. Copy a sensitive clip only for manual paste. */
    fun launchSubscribedApp(
        context: Context,
        app: SubscribedAiApp,
        promptText: String
    ): AppLaunchOutcome {
        // 1. Try direct ACTION_SEND text share into the target native app
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage(app.packageName)
            putExtra(Intent.EXTRA_TEXT, promptText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val canShareDirect = runCatching {
            sendIntent.resolveActivity(context.packageManager) != null
        }.getOrDefault(false)
        if (canShareDirect) {
            val started = runCatching { context.startActivity(sendIntent) }.isSuccess
            if (started) return AppLaunchOutcome.SHARED_TO_NATIVE_APP
        }

        // Clipboard fallbacks require the same explicit preview approval as direct sharing.
        val copied = runCatching {
            SecureClipboardHelper.copySensitiveSecret(context, "Rynpace AI Prompt", promptText)
        }.getOrDefault(false)
        if (!copied) return AppLaunchOutcome.COPY_FAILED

        // 2. Open the installed app for a manual paste.
        val launchIntent = runCatching {
            context.packageManager.getLaunchIntentForPackage(app.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
        if (launchIntent != null) {
            val started = runCatching { context.startActivity(launchIntent) }.isSuccess
            if (started) return AppLaunchOutcome.OPENED_NATIVE_APP_CLIPBOARD
        }

        // 3. Fallback: open the official web app in the user's browser (prompt already on clipboard)
        val webIntent = Intent(Intent.ACTION_VIEW, app.webUrl.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val openedWeb = runCatching { context.startActivity(webIntent) }.isSuccess
        return if (openedWeb) AppLaunchOutcome.OPENED_WEB_FALLBACK else AppLaunchOutcome.COPIED_ONLY
    }

    fun buildChatGptCustomGptInstructions(publicDomain: String): String {
        val domainHint = publicDomain.ifBlank { "your configured relay" }
        return """
            You are my personal Rynpace Fitness & Nutrition Coach connected directly to my phone ($domainHint).
            - Always call getTodaySummary or getMuscleRecovery before recommending calories or training sessions.
            - Keep coaching sharp, evidence-based, and scannable.
            - When I ask you to log food, water, workouts, or weight, call the Rynpace write action (it queues safely for my tap approval on-device).
            - Never invent logged data; rely only on live responses from my Rynpace API.
        """.trimIndent()
    }

    fun buildGeminiGemInstructions(): String = """
        You are my Rynpace Fitness, Strength & Nutrition Coach.
        When I share my live Rynpace snapshot, analyze my remaining macros, recovery %, and recent lifts concisely.
        Whenever I ask to log a meal, water, workout, weight, routine, or weekly split, include a Rynpace action tag at the bottom of your reply so I can share it straight back into Rynpace:
        <rynpace_propose type="LOG_FOOD">{"name":"Meal Name","calories":520,"proteinG":42,"carbsG":48,"fatG":16,"servingGrams":300,"mealSlot":"LUNCH"}</rynpace_propose>
        Supported types: LOG_FOOD, LOG_WATER, LOG_WORKOUT, LOG_WEIGHT, SAVE_ROUTINE, APPLY_WEEKLY_SPLIT.
    """.trimIndent()
}
