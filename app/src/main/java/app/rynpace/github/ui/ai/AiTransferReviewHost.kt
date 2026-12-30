package app.rynpace.github.ui.ai

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.data.ai.AiTransferReview
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

@Composable
internal fun AiTransferReviewHost(review: AiTransferReview) {
    val request by review.pending.collectAsStateWithLifecycle()
    DisposableEffect(review) { onDispose { review.cancel() } }
    val current = request ?: return
    val transfer = current.data
    val uriHandler = LocalUriHandler.current
    val cancel = { review.respond(current, false) }
    key(current) {
        AlertDialog(
            onDismissRequest = cancel,
            title = { Text("Review before sharing") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(transfer.destination, style = MaterialTheme.typography.titleMedium)
                    if (transfer.assistantHandoff) {
                        Text("This handoff can copy the full prompt to your clipboard and open the assistant app or website. Check the signed-in account there.")
                    }
                    Text("The recipient can store your prompt, attachments and responses. Clearing Rynpace history or disconnecting only affects this device. Manage remote copies with the recipient.")
                    val link = transfer.policyUrl
                    if (link == null) {
                        Text("Retention for this endpoint is unknown. Check with its operator before sharing.")
                    } else {
                        TextButton(onClick = { runCatching { uriHandler.openUri(link) } }) {
                            Text("Provider privacy and account controls")
                        }
                    }
                    Text("To change what is shared, cancel and edit the sharing options in AI Coach.")
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (transfer.instructions.isNotEmpty()) {
                                Text("Instructions and context", style = MaterialTheme.typography.titleSmall)
                                Text(transfer.instructions, modifier = Modifier.testTag("ai_context_preview"))
                            }
                            transfer.messages.forEachIndexed { i, item ->
                                val label = if (i == transfer.messages.lastIndex) "Current request" else "History · ${item.role.name}"
                                Text(label, style = MaterialTheme.typography.titleSmall)
                                Text(item.text, modifier = Modifier.testTag("ai_message_preview_$i"))
                                if (item.imageBase64Jpeg != null) Text("Includes the selected meal photo (JPEG)")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { review.respond(current, true) }, modifier = Modifier.testTag("ai_transfer_send")) {
                    Text(if (transfer.assistantHandoff) "Continue to assistant" else "Send once")
                }
            },
            dismissButton = {
                TextButton(onClick = cancel, modifier = Modifier.testTag("ai_transfer_cancel")) { Text("Cancel") }
            }
        )
    }
}
