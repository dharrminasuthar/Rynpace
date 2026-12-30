package app.rynpace.github.ui.workout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rynpace.github.R
import app.rynpace.github.data.preferences.UserPreferences
import kotlinx.coroutines.flow.StateFlow

/** A missing service or denied permission must leave other opted-in channels operational. */
internal fun deliverTimerAlerts(
    prefs: UserPreferences,
    hasPermission: () -> Boolean,
    vibrate: () -> Unit,
    speak: () -> Unit,
    notify: () -> Unit
) {
    if (prefs.restVibrationEnabled) runCatching(vibrate)
    if (prefs.voiceCuesEnabled) runCatching(speak)
    if (prefs.notificationsEnabled && prefs.restAlertEnabled) runCatching {
        if (hasPermission()) notify()
    }
}

@Composable
internal fun rememberRestCompletion(timer: StateFlow<RestTimerState>): androidx.compose.runtime.State<RestTimerState?> {
    val current = timer.collectAsStateWithLifecycle()
    return remember(current) { derivedStateOf { current.value.takeIf { it.completed } } }
}

@Composable
internal fun RestCompletionHost(
    timer: StateFlow<RestTimerState>,
    sheetVisible: Boolean,
    dismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val completion = rememberRestCompletion(timer)
    Column(Modifier.fillMaxSize()) {
        RestCompletionContent(completion.value, sheetVisible, dismiss)
        val inset = if (completion.value != null) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier
        Box(Modifier.weight(1f).fillMaxWidth().then(inset)) { content() }
    }
}

@Composable
private fun RestCompletionContent(completed: RestTimerState?, sheetVisible: Boolean, dismiss: () -> Unit) {
    val rest = completed ?: return
    // The timer sheet owns the live region if open at expiry. Dismissing it must
    // leave a readable reminder without announcing the same event again.
    val announceHere = rememberSaveable { !sheetVisible }
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val exercise = rest.exerciseLabel
            Text(
                if (exercise.isNullOrBlank()) stringResource(R.string.timer_complete)
                else stringResource(R.string.timer_complete_exercise, exercise),
                modifier = Modifier.weight(1f).testTag("rest_completed").semantics {
                    if (announceHere) liveRegion = LiveRegionMode.Polite
                }
            )
            TextButton(onClick = dismiss, modifier = Modifier.testTag("rest_complete_dismiss")) {
                Text(stringResource(R.string.timer_dismiss), color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}
