package app.rynpace.github.data.platform

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

/**
 * Centralized clipboard utility distinguishing ordinary public setup snippets from private
 * credentials (Gemini report follow-up #2).
 *
 * - Public setup copies use standard plain text with redacted credential placeholders.
 * - Sensitive copies set Android's sensitive clipboard extra (`ClipDescription.EXTRA_IS_SENSITIVE`
 *   on API 33+, `"android.content.extra.IS_SENSITIVE"` on API 29–32) so OS clipboard previews
 *   and smart-preview overlays conceal the value.
 * - Never echoes the copied secret into confirmation messages or logs, and never clears unrelated
 *   clipboard entries automatically.
 */
object SecureClipboardHelper {

    const val REDACTED_TOKEN_PLACEHOLDER = "<YOUR_COREMETRIC_TOKEN>"
    private const val LEGACY_EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

    /**
     * Masks a private token for on-screen display so it cannot be casually shoulder-surfed.
     */
    fun maskSecretForDisplay(secret: String, prefix: String = ""): String {
        val clean = secret.trim()
        if (clean.isEmpty()) return "${prefix}Not generated yet"
        val masked = if (clean.length > 10) {
            "${clean.take(4)}••••••••${clean.takeLast(4)}"
        } else {
            "••••••••"
        }
        return "$prefix$masked"
    }

    /**
     * Copies public, non-secret setup text (such as endpoint URLs or redacted config templates)
     * without setting the sensitive flag.
     */
    fun copyPublicSetupText(
        context: Context,
        label: String,
        text: String
    ): Boolean {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        val clip = ClipData.newPlainText(label, text)
        cm.setPrimaryClip(clip)
        return true
    }

    /**
     * Copies a private credential (e.g., Bearer token or Authorization header) using the platform
     * sensitive clipboard flag so Android conceals it in clipboard previews.
     */
    fun copySensitiveSecret(
        context: Context,
        label: String,
        secret: String
    ): Boolean {
        if (secret.isBlank()) return false
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        val clip = buildSensitiveClipData(label, secret)
        cm.setPrimaryClip(clip)
        return true
    }

    /**
     * Builds a [ClipData] with the platform sensitive extra attached. Exposed for unit tests.
     */
    fun buildSensitiveClipData(label: String, secret: String): ClipData {
        val clip = ClipData.newPlainText(label, secret)
        val extras = PersistableBundle().apply {
            val key = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ClipDescription.EXTRA_IS_SENSITIVE
            } else {
                LEGACY_EXTRA_IS_SENSITIVE
            }
            putBoolean(key, true)
        }
        clip.description.extras = extras
        return clip
    }
}
