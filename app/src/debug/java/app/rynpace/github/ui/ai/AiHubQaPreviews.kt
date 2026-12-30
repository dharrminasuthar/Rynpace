package app.rynpace.github.ui.ai

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.rynpace.github.data.ai.AiChatMessage
import app.rynpace.github.data.ai.AiMessageRole
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.PendingAgentWrite
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.ai.SubscribedAiApp
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.theme.CoreMetricTheme

@Preview(name = "AI Coach Tab Light 360dp", widthDp = 360, heightDp = 740, showBackground = true)
@Preview(name = "AI Coach Tab Dark 360dp", widthDp = 360, heightDp = 740, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun AiCoachTabQaPreview() {
    val profile = AiProviderProfile(
        id = "gemini-default",
        name = "Gemini Coach",
        providerType = AiProviderType.GEMINI,
        baseUrl = "https://generativelanguage.googleapis.com/v1beta",
        modelId = "gemini-2.5-flash"
    )
    val pending = listOf(
        PendingAgentWrite(
            id = "prop-1",
            source = "AI Coach",
            actionType = PendingWriteActionType.LOG_WATER,
            title = "Log 500 ml Water",
            summary = "Add 500 ml to today's hydration total",
            payloadJson = """{"amountMl":500}"""
        )
    )
    val state = AiHubUiState(
        messages = listOf(
            AiChatMessage(
                id = "m1",
                role = AiMessageRole.USER,
                content = "Log 500 ml of water and check if I hit my protein target."
            ),
            AiChatMessage(
                id = "m2",
                role = AiMessageRole.ASSISTANT,
                content = "You're at 132g / 165g protein today (33g remaining). I drafted a 500 ml water log below for your approval.",
                providerLabel = "Gemini Coach (gemini-2.5-flash)",
                proposalIds = listOf("prop-1")
            )
        )
    )
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            AiCoachChatTab(
                activeProfile = profile,
                allProfiles = listOf(profile),
                preferredSubscribedApp = SubscribedAiApp.CHATGPT,
                uiState = state,
                pendingWrites = pending,
                prefs = UserPreferences(displayName = "Alex"),
                onSelectProfile = {},
                onSelectSubscribedApp = {},
                onAskInSubscribedApp = { _, _ -> },
                onOpenImportReplyDialog = {},
                onOpenConnectorWizard = {},
                onQuickSetupProvider = {},
                onUpdateContext = {},
                onSendMessage = {},
                onRetryFailedMessage = {},
                onDismissFailure = {},
                onApproveWrite = {},
                onRejectWrite = {},
                onOpenMealLogger = {},
                onOpenWorkoutLogger = {},
                onOpenSplitArchitect = {}
            )
        }
    }
}
