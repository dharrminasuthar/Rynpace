package app.rynpace.github.data.ai

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Immutable, short-lived input to the provider adapter. Never persisted or logged. */
data class AiTransfer(
    val destination: String,
    val policyUrl: String?,
    val instructions: String,
    val messages: List<AiRequestMessage>,
    val assistantHandoff: Boolean = false
)

class AiTransferReview {
    class Request internal constructor(val data: AiTransfer) {
        internal val decision = CompletableDeferred<Boolean>()
    }

    private val queueMutex = Mutex()
    private val active = MutableStateFlow<Request?>(null)
    val pending = active.asStateFlow()

    suspend fun confirm(data: AiTransfer): Boolean = queueMutex.withLock {
        val request = Request(data.copy(messages = data.messages.toList()))
        if (!active.compareAndSet(null, request)) return@withLock false
        return@withLock try {
            request.decision.await()
        } finally {
            active.compareAndSet(request, null)
        }
    }

    fun respond(request: Request, approve: Boolean) {
        if (active.compareAndSet(request, null)) request.decision.complete(approve)
    }

    fun cancel() {
        active.value?.let { respond(it, false) }
    }
}

internal fun providerPolicy(host: String): String? = when (host.lowercase()) {
    "api.openai.com" -> "https://platform.openai.com/docs/guides/your-data"
    "api.anthropic.com" -> "https://privacy.claude.com/en/articles/7996866-how-long-do-you-store-my-organization-s-data"
    "generativelanguage.googleapis.com" -> "https://ai.google.dev/gemini-api/terms"
    else -> null
}

internal fun SubscribedAiApp.privacyControls(): String = when (this) {
    SubscribedAiApp.CHATGPT -> "https://help.openai.com/en/articles/8983778-chat-and-file-retention-in-chatgpt"
    SubscribedAiApp.CLAUDE -> "https://privacy.claude.com/"
    SubscribedAiApp.GEMINI -> "https://support.google.com/gemini/answer/13594961"
}
