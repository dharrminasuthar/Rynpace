package app.rynpace.github.ui.ai

import app.rynpace.github.R
import androidx.compose.ui.platform.LocalConfiguration
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import java.util.Locale

// A recognizer can cause the host activity to be recreated before the result returns.
@Composable
internal fun rememberDictationDraft() = rememberSaveable { mutableStateOf("") }

/**
 * Zero-permission hands-free voice dictation helper built on Android's system Speech Recognizer
 * (`RecognizerIntent.ACTION_RECOGNIZE_SPEECH`). Requires NO `RECORD_AUDIO` permission and stays
 * fully compliant with Google Play least-privilege guidelines.
 */
@Composable
fun rememberVoiceDictationLauncher(
    prompt: String,
    onTextRecognized: (String) -> Unit,
    onUnavailable: (String) -> Unit = {}
): () -> Unit {
    val contextLabels = androidx.compose.ui.platform.LocalResources.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.ROOT
    val latestOnText = rememberUpdatedState(onTextRecognized)
    val latestOnUnavailable = rememberUpdatedState(onUnavailable)

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val bestTranscript = matches?.firstOrNull { it.isNotBlank() }?.trim()
            if (bestTranscript == null) latestOnUnavailable.value(contextLabels.getString(R.string.dictation_empty))
            else latestOnText.value(bestTranscript)
        } else if (result.resultCode != Activity.RESULT_CANCELED) {
            latestOnUnavailable.value(contextLabels.getString(R.string.dictation_failed))
        }
    }

    return {
        val intent = speechInputIntent(prompt, locale)
        try {
            speechLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            latestOnUnavailable.value(contextLabels.getString(R.string.dictation_unavailable))
        } catch (_: Exception) {
            latestOnUnavailable.value(contextLabels.getString(R.string.dictation_failed))
        }
    }
}

internal fun speechInputIntent(prompt: String, locale: Locale = Locale.getDefault()): Intent =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        val languageTag = locale.toLanguageTag().trim()
        if (languageTag.isNotEmpty() && !languageTag.equals("und", ignoreCase = true)) {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        }
        putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }
