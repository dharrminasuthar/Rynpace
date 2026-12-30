package app.rynpace.github.ui.components

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PendingUndoEntry<T>(
    val token: Long,
    val label: String,
    val payload: T,
    val expiresAtEpochMs: Long,
    val expiresAtMonotonicMs: Long
)

/**
 * Thread-safe, bounded Undo recovery queue shared across reversible destructive actions.
 *
 * Guarantees:
 * - Handles rapid repeated deletions up to [maxEntries] without dropping recent items.
 * - Expires entries deterministically using both monotonic and wall-clock bounds.
 * - Executes optional [onExpired] cleanup ONLY when an entry expires or is dismissed (never on undo).
 * - Preserves clear error handling if restoration fails.
 */
class BoundedUndoQueue<T>(
    private val scope: CoroutineScope,
    private val windowMs: Long = DEFAULT_UNDO_WINDOW_MS,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val wallClockNowMs: () -> Long = { System.currentTimeMillis() },
    private val monotonicNowMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val onExpired: suspend (PendingUndoEntry<T>) -> Unit = {}
) {
    private val mutex = Mutex()
    private var tokenSeq = 0L
    private val expiryJobs = mutableMapOf<Long, Job>()

    private val _entries = MutableStateFlow<List<PendingUndoEntry<T>>>(emptyList())
    val entries: StateFlow<List<PendingUndoEntry<T>>> = _entries.asStateFlow()

    private fun isExpired(
        entry: PendingUndoEntry<T>,
        nowWallMs: Long = wallClockNowMs(),
        nowMonoMs: Long = monotonicNowMs()
    ): Boolean {
        return nowMonoMs >= entry.expiresAtMonotonicMs || nowWallMs >= entry.expiresAtEpochMs
    }

    private suspend fun pruneExpiredLocked(): List<PendingUndoEntry<T>> {
        val nowWall = wallClockNowMs()
        val nowMono = monotonicNowMs()
        val (expired, active) = _entries.value.partition { isExpired(it, nowWall, nowMono) }
        if (expired.isNotEmpty()) {
            expired.forEach { expiryJobs.remove(it.token)?.cancel() }
            _entries.value = active
        }
        return expired
    }

    suspend fun enqueue(label: String, payload: T): PendingUndoEntry<T> {
        val expiredToFinalize = mutableListOf<PendingUndoEntry<T>>()
        val created = mutex.withLock {
            expiredToFinalize += pruneExpiredLocked()
            val boundedWindow = windowMs.coerceAtLeast(1L)
            val nowWall = wallClockNowMs()
            val nowMono = monotonicNowMs()
            val token = ++tokenSeq
            val entry = PendingUndoEntry(
                token = token,
                label = label,
                payload = payload,
                expiresAtEpochMs = nowWall + boundedWindow,
                expiresAtMonotonicMs = nowMono + boundedWindow
            )
            val next = _entries.value + entry
            if (next.size > maxEntries) {
                val evicted = next.dropLast(maxEntries)
                evicted.forEach { expiryJobs.remove(it.token)?.cancel() }
                expiredToFinalize += evicted
            }
            _entries.value = next.takeLast(maxEntries)
            expiryJobs[token] = scope.launch {
                delay(boundedWindow)
                expire(token)
            }
            entry
        }
        expiredToFinalize.forEach { runCatching { onExpired(it) } }
        return created
    }

    suspend fun undo(
        token: Long? = null,
        restore: suspend (T) -> Unit
    ): Result<PendingUndoEntry<T>?> {
        val expiredToFinalize = mutableListOf<PendingUndoEntry<T>>()
        val candidate = mutex.withLock {
            expiredToFinalize += pruneExpiredLocked()
            val target = if (token != null) {
                _entries.value.firstOrNull { it.token == token }
            } else {
                _entries.value.lastOrNull()
            } ?: return@withLock null
            expiryJobs.remove(target.token)?.cancel()
            _entries.value = _entries.value.filterNot { it.token == target.token }
            target
        }
        expiredToFinalize.forEach { runCatching { onExpired(it) } }
        if (candidate == null) return Result.success(null)
        return try {
            restore(candidate.payload)
            Result.success(candidate)
        } catch (e: CancellationException) {
            throw e
        } catch (err: Throwable) {
            Result.failure(err)
        }
    }

    suspend fun dismiss(token: Long? = null): PendingUndoEntry<T>? {
        val expiredToFinalize = mutableListOf<PendingUndoEntry<T>>()
        val removed = mutex.withLock {
            expiredToFinalize += pruneExpiredLocked()
            val target = if (token != null) {
                _entries.value.firstOrNull { it.token == token }
            } else {
                _entries.value.lastOrNull()
            } ?: return@withLock null
            expiryJobs.remove(target.token)?.cancel()
            _entries.value = _entries.value.filterNot { it.token == target.token }
            target
        }
        expiredToFinalize.forEach { runCatching { onExpired(it) } }
        if (removed != null) {
            runCatching { onExpired(removed) }
        }
        return removed
    }

    suspend fun expire(token: Long) {
        val removed = mutex.withLock {
            expiryJobs.remove(token)?.cancel()
            val target = _entries.value.firstOrNull { it.token == token } ?: return@withLock null
            _entries.value = _entries.value.filterNot { it.token == token }
            target
        }
        if (removed != null) {
            runCatching { onExpired(removed) }
        }
    }

    companion object {
        const val DEFAULT_UNDO_WINDOW_MS: Long = 8_000L
        const val DEFAULT_MAX_ENTRIES: Int = 5
    }
}

@Composable
fun UndoRecoveryBanner(
    message: String,
    queuedCount: Int,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
    bannerTag: String,
    undoButtonTag: String,
    dismissButtonTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(bannerTag),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (queuedCount > 1) {
                    Text(
                        text = "$queuedCount recent deletions available to undo",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.78f)
                    )
                }
            }
            TextButton(
                onClick = onUndo,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(undoButtonTag)
            ) {
                Text(
                    text = "UNDO",
                    color = MaterialTheme.colorScheme.inversePrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(dismissButtonTag)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss undo banner",
                    tint = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Standardized confirmation dialog for permanent, cascading, or file-backed destructive operations.
 * Always names the affected record and summarizes dependent records or files impacted.
 */
@Composable
fun DestructiveConfirmDialog(
    title: String,
    recordName: String,
    impactSummary: String,
    confirmLabel: String = "Delete",
    cancelLabel: String = "Cancel",
    dialogTag: String = "destructive_confirm_dialog",
    confirmButtonTag: String = "destructive_confirm_button",
    cancelButtonTag: String = "destructive_cancel_button",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(dialogTag),
        icon = {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = recordName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
                Text(
                    text = impactSummary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(confirmButtonTag)
            ) {
                Text(confirmLabel, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(cancelButtonTag)
            ) {
                Text(cancelLabel)
            }
        }
    )
}


@Composable
internal fun <T> RecentRemoval(
    entries: List<PendingUndoEntry<T>>,
    onUndo: (Long) -> Unit,
    onDismiss: (Long) -> Unit
) {
    val current = entries.lastOrNull() ?: return
    UndoRecoveryBanner(
        message = androidx.compose.ui.res.stringResource(app.rynpace.github.R.string.rynpace_removed, current.label),
        queuedCount = entries.size,
        onUndo = { onUndo(current.token) },
        onDismiss = { onDismiss(current.token) },
        bannerTag = "recent_removal", undoButtonTag = "recent_removal_undo",
        dismissButtonTag = "recent_removal_dismiss"
    )
}
