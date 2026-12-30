package app.rynpace.github.data.platform

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Lightweight on-device Android TextToSpeech helper for hands-free gym timer & HIIT voice cues.
 */
class VoiceCueHelper(context: Context) {

    @Volatile
    private var isReady: Boolean = false
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.getDefault())
                isReady = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED
                tts?.setSpeechRate(1.08f)
            }
        }
    }

    fun speak(text: String) {
        if (!isReady || text.isBlank()) return
        runCatching {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "coremetric_cue_${System.currentTimeMillis()}")
        }
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
            tts = null
            isReady = false
        }
    }
}
