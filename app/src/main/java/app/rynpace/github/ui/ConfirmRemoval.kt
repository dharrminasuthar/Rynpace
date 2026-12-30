package app.rynpace.github.ui

import app.rynpace.github.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** Keep the confirmation tied to one row. Removing the row or leaving the screen cancels it. */
@Composable
internal fun confirmRemoval(
    identity: Any,
    label: String,
    impact: String = stringResource(R.string.removal_scope),
    action: () -> Unit
): () -> Unit {
    var asking by remember(identity, label) { mutableStateOf(false) }
    if (asking) {
        ScrollableFormDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.removal_title, label)) },
            text = { Text(impact) },
            dismissButton = { TextButton(onClick = { asking = false },
                modifier = Modifier.testTag("removal_cancel")) { Text(stringResource(R.string.removal_cancel)) } },
            confirmButton = {
                Button(onClick = {
                    if (asking) {
                        asking = false
                        action()
                    }
                }, modifier = Modifier.testTag("removal_confirm")) { Text(stringResource(R.string.removal_action)) }
            }
        )
    }
    return { asking = true }
}
