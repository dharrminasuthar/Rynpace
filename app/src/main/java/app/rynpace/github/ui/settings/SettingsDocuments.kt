package app.rynpace.github.ui.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

enum class SettingsFile(val mime: String) {
    CSV("text/csv"), PLAIN("application/json"), ENCRYPTED("application/json"),
    RESTORE("application/json"), FOODS("text/*"), WORKOUTS("text/*")
}

internal class PendingDocument {
    class Selection(val kind: SettingsFile?, val uri: Uri?, val failure: Boolean)
    var result by mutableStateOf<Selection?>(null)
        private set
    private var pending: SettingsFile? = null
    private var password: String? = null

    fun begin(kind: SettingsFile, secret: String?): Boolean {
        if (pending != null || result != null) return false
        pending = kind
        password = secret
        return true
    }

    fun receive(uri: Uri?, failed: Boolean = false) {
        if (result != null) return
        if (uri == null || failed) password = null
        result = Selection(pending, uri, failed || pending == null)
        pending = null
    }

    // In-memory only. A reconstructed process cannot reuse a previous authorization.
    fun claim(selection: Selection, consume: (String?) -> Unit) {
        if (result !== selection) return
        val secret = password
        password = null
        result = null
        consume(secret)
    }
}

fun interface SettingsDocumentPicker {
    fun launch(kind: SettingsFile, filename: String?, password: String?)
}

@Composable
internal fun rememberSettingsDocuments(
    coordinator: DataTransferViewModel,
    onReturn: () -> Unit
): SettingsDocumentPicker {
    val documents = coordinator.documents
    var outstanding by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
        if (outstanding) {
            outstanding = false
            val ok = response.resultCode == Activity.RESULT_OK
            val uri = if (ok) response.data?.data else null
            documents.receive(uri, failed = ok && uri == null)
            onReturn()
        }
    }
    return SettingsDocumentPicker { kind, filename, password ->
        if (!outstanding && documents.begin(kind, password)) {
            outstanding = true
            val intent = if (filename == null) {
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(kind.mime, "application/octet-stream", "*/*"))
                }
            } else {
                Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    type = kind.mime
                    putExtra(Intent.EXTRA_TITLE, filename)
                }
            }
            try {
                launcher.launch(intent.addCategory(Intent.CATEGORY_OPENABLE))
            } catch (_: Exception) {
                outstanding = false
                documents.receive(null, failed = true)
            }
        }
    }
}
