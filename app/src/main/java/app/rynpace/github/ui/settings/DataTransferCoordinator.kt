package app.rynpace.github.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class DataTransferKind(val label: String) {
    BACKUP_EXPORT("JSON Backup Export"),
    ENCRYPTED_BACKUP_EXPORT("Encrypted Backup Export"),
    BACKUP_RESTORE("JSON Backup Restore"),
    CSV_EXPORT("CSV Export"),
    CSV_WORKOUT_IMPORT("Workout CSV Import"),
    CSV_NUTRITION_IMPORT("Nutrition CSV Import"),
    FAMILY_PACK_IMPORT("Family Pack Import")
}

enum class DataTransferStage(val label: String) {
    PREPARING("Preparing"),
    TRANSFERRING("Transferring"),
    VALIDATING("Validating"),
    COMMITTING("Saving")
}

enum class DataTransferOutcome(val label: String) {
    SUCCESS("Completed"),
    PARTIAL("Completed with Warnings"),
    CANCELLED("Cancelled"),
    FAILED("Failed")
}

sealed interface DataTransferUiState {
    data object Idle : DataTransferUiState

    data class InProgress(
        val operationId: Long,
        val kind: DataTransferKind,
        val stage: DataTransferStage,
        val message: String,
        val progressFraction: Float? = null,
        val cancellable: Boolean = true
    ) : DataTransferUiState

    data class Terminal(
        val operationId: Long,
        val kind: DataTransferKind,
        val outcome: DataTransferOutcome,
        val headline: String,
        val sectionCounts: List<String> = emptyList(),
        val retryHint: String? = null
    ) : DataTransferUiState
}

data class DataTransferCompletion(
    val outcome: DataTransferOutcome,
    val headline: String,
    val sectionCounts: List<String> = emptyList(),
    val retryHint: String? = null
)

interface DataTransferScope {
    fun updateStage(
        stage: DataTransferStage,
        message: String,
        progressFraction: Float? = null,
        cancellable: Boolean = true
    )
    fun checkNotCancelled()
}

/**
 * Lifecycle-aware owner for JSON backup, encrypted backup, and CSV import/export transfers (Audit 23).
 *
 * - Survives configuration changes (rotation) when scoped via ViewModelStoreOwner.
 * - Guarantees at most one active transfer at a time, blocking duplicate taps.
 * - Exposes preparation, transfer, validation, commit, and distinct terminal states.
 */
class DataTransferViewModel : ViewModel() {
    internal val documents = PendingDocument()


    private val _state = MutableStateFlow<DataTransferUiState>(DataTransferUiState.Idle)
    val state: StateFlow<DataTransferUiState> = _state.asStateFlow()

    // Only the small UI request crosses the composition boundary. The CSV stays in the
    // running ViewModel job while Android recreates the picker or the Settings screen.
    internal class CsvRequest(val fileName: String, val shareUri: Uri?, val label: String)
    private val pendingRequest = MutableStateFlow<CsvRequest?>(null)
    internal val csvRequest = pendingRequest.asStateFlow()
    private var destination: CompletableDeferred<Uri?>? = null

    internal fun claimCsvRequest(request: CsvRequest): Boolean =
        pendingRequest.compareAndSet(request, null)

    internal fun completeCsvRequest(uri: Uri?) {
        destination?.complete(uri)
    }

    internal fun failCsvRequest(error: Exception) {
        destination?.completeExceptionally(error)
    }

    internal fun exportCsv(
        label: String,
        fileName: String,
        build: suspend () -> String,
        prepareShare: (suspend (String) -> Uri)?,
        write: suspend (Uri, String) -> Unit
    ): Boolean = launchTransfer(DataTransferKind.CSV_EXPORT, initialMessage = "Preparing $label CSV…") {
        val csv = build()
        checkNotCancelled()
        val shareUri = prepareShare?.invoke(csv)
        val request = CsvRequest(fileName, shareUri, label)
        updateStage(DataTransferStage.TRANSFERRING,
            if (shareUri == null) "Choose a CSV destination…" else "Opening the share sheet…",
            cancellable = false)
        val result = CompletableDeferred<Uri?>()
        destination = result
        pendingRequest.value = request
        val uri = try {
            result.await()
        } finally {
            pendingRequest.value = null
            destination = null
        }
        when {
            shareUri != null -> DataTransferCompletion(DataTransferOutcome.SUCCESS, "Opened the share sheet for $label CSV.")
            uri == null -> DataTransferCompletion(DataTransferOutcome.CANCELLED, "CSV export cancelled.")
            else -> {
                updateStage(DataTransferStage.COMMITTING, "Writing $label CSV…", cancellable = false)
                write(uri, csv)
                DataTransferCompletion(DataTransferOutcome.SUCCESS, "Exported $label to CSV.",
                    sectionCounts = listOf("Export scope: $label"))
            }
        }
    }

    private val inFlight = AtomicBoolean(false)
    private val idCounter = AtomicLong(0L)
    private val userCancelledCurrent = AtomicBoolean(false)
    @Volatile
    private var activeJob: Job? = null

    val isBusy: Boolean
        get() = inFlight.get()

    /**
     * Starts a transfer if none is currently running. Returns false immediately when a transfer
     * is already in progress so duplicate taps cannot spawn parallel writes.
     */
    fun launchTransfer(
        kind: DataTransferKind,
        initialStage: DataTransferStage = DataTransferStage.PREPARING,
        initialMessage: String = "Preparing ${kind.label.lowercase()}...",
        cancellable: Boolean = true,
        block: suspend DataTransferScope.() -> DataTransferCompletion
    ): Boolean {
        if (!inFlight.compareAndSet(false, true)) {
            return false
        }
        val opId = idCounter.incrementAndGet()
        userCancelledCurrent.set(false)
        _state.value = DataTransferUiState.InProgress(
            operationId = opId,
            kind = kind,
            stage = initialStage,
            message = initialMessage,
            progressFraction = null,
            cancellable = cancellable
        )

        val job = viewModelScope.launch {
            val transferScope = object : DataTransferScope {
                override fun updateStage(
                    stage: DataTransferStage,
                    message: String,
                    progressFraction: Float?,
                    cancellable: Boolean
                ) {
                    coroutineContext.ensureActive()
                    _state.value = DataTransferUiState.InProgress(
                        operationId = opId,
                        kind = kind,
                        stage = stage,
                        message = message,
                        progressFraction = progressFraction?.coerceIn(0f, 1f),
                        cancellable = cancellable
                    )
                }

                override fun checkNotCancelled() {
                    coroutineContext.ensureActive()
                }
            }

            try {
                val completion = transferScope.block()
                _state.value = DataTransferUiState.Terminal(
                    operationId = opId,
                    kind = kind,
                    outcome = completion.outcome,
                    headline = completion.headline,
                    sectionCounts = completion.sectionCounts,
                    retryHint = completion.retryHint
                )
            } catch (ce: CancellationException) {
                if (userCancelledCurrent.get()) {
                    _state.value = DataTransferUiState.Terminal(
                        operationId = opId,
                        kind = kind,
                        outcome = DataTransferOutcome.CANCELLED,
                        headline = "${kind.label} was cancelled.",
                        retryHint = "No incomplete data was committed. You can start again whenever ready."
                    )
                } else {
                    throw ce
                }
            } catch (err: Throwable) {
                _state.value = DataTransferUiState.Terminal(
                    operationId = opId,
                    kind = kind,
                    outcome = DataTransferOutcome.FAILED,
                    headline = err.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "${kind.label} failed.",
                    retryHint = "Check available storage or file permissions, then retry."
                )
            } finally {
                activeJob = null
                inFlight.set(false)
            }
        }
        activeJob = job
        return true
    }

    fun cancelActiveTransfer() {
        val current = _state.value as? DataTransferUiState.InProgress ?: return
        if (!current.cancellable) return
        userCancelledCurrent.set(true)
        activeJob?.cancel()
    }

    fun dismissTerminalState() {
        if (_state.value is DataTransferUiState.Terminal) {
            _state.value = DataTransferUiState.Idle
        }
    }
}

@Composable
fun DataTransferStatusBanner(
    state: DataTransferUiState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (state) {
        DataTransferUiState.Idle -> Unit

        is DataTransferUiState.InProgress -> {
            Surface(
                modifier = modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("data_transfer_progress_banner"),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${state.kind.label} • ${state.stage.label}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.testTag("data_transfer_stage_label")
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        if (state.cancellable) {
                            OutlinedButton(
                                onClick = onCancel,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("data_transfer_cancel_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                    if (state.progressFraction != null) {
                        LinearProgressIndicator(
                            progress = { state.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("data_transfer_progress_bar")
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("data_transfer_progress_bar")
                        )
                    }
                }
            }
        }

        is DataTransferUiState.Terminal -> {
            val isAssertive = state.outcome == DataTransferOutcome.FAILED ||
                state.outcome == DataTransferOutcome.CANCELLED
            val accentColor = when (state.outcome) {
                DataTransferOutcome.SUCCESS -> MaterialTheme.colorScheme.primary
                DataTransferOutcome.PARTIAL -> MaterialTheme.colorScheme.tertiary
                DataTransferOutcome.CANCELLED -> MaterialTheme.colorScheme.outline
                DataTransferOutcome.FAILED -> MaterialTheme.colorScheme.error
            }
            val containerColor = when (state.outcome) {
                DataTransferOutcome.SUCCESS -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                DataTransferOutcome.PARTIAL -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                DataTransferOutcome.CANCELLED -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                DataTransferOutcome.FAILED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
            }
            val icon = when (state.outcome) {
                DataTransferOutcome.SUCCESS -> Icons.Default.CheckCircle
                DataTransferOutcome.PARTIAL -> Icons.Default.WarningAmber
                DataTransferOutcome.CANCELLED -> Icons.Default.Cancel
                DataTransferOutcome.FAILED -> Icons.Default.ErrorOutline
            }

            Surface(
                modifier = modifier
                    .fillMaxWidth()
                    .semantics {
                        liveRegion = if (isAssertive) LiveRegionMode.Assertive else LiveRegionMode.Polite
                    }
                    .testTag("data_transfer_terminal_banner"),
                shape = RoundedCornerShape(16.dp),
                color = containerColor,
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = state.outcome.label,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${state.kind.label} — ${state.outcome.label}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("data_transfer_outcome_label")
                            )
                            Text(
                                text = state.headline,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("data_transfer_dismiss_button")
                        ) {
                            Text("Dismiss")
                        }
                    }
                    if (state.sectionCounts.isNotEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.testTag("data_transfer_section_counts")
                        ) {
                            state.sectionCounts.forEach { countLine ->
                                Text(
                                    text = "• $countLine",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    state.retryHint?.let { hint ->
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            modifier = Modifier.testTag("data_transfer_retry_hint")
                        )
                    }
                }
            }
        }
    }
}
