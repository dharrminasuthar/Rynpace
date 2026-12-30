package app.rynpace.github.ui.settings

import app.rynpace.github.R
import androidx.compose.ui.res.pluralStringResource
import android.app.ActivityManager
import android.content.Context
import app.rynpace.github.widget.CoreMetricWidgetProvider
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.rynpace.github.data.ai.AiVaultState
import app.rynpace.github.ui.ScrollableFormDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.preferences.UserPreferencesRepository

sealed class ConnectedService {
    data object Health : ConnectedService()
    data object Bridge : ConnectedService()
    data class Model(val id: String, val name: String) : ConnectedService()
    data class Tool(val id: String, val name: String) : ConnectedService()

    fun label(context: Context) = when (this) {
        Health -> context.getString(R.string.privacy_health)
        Bridge -> context.getString(R.string.privacy_bridge)
        is Model -> context.getString(R.string.privacy_profile, name)
        is Tool -> context.getString(R.string.privacy_tool, name)
    }
}

@Composable
internal fun PrivacyCenter(
    locked: Boolean,
    healthGrants: Int,
    syncing: Boolean,
    services: AiVaultState,
    permissionRevision: Int,
    navigate: (String) -> Unit,
    disconnect: suspend (ConnectedService) -> Unit,
    refresh: () -> Unit,
    onClose: () -> Unit,
    transferActive: Boolean = false,
    healthDisconnectPending: Boolean = false,
    clearLocal: suspend (Context) -> Boolean = ::requestLocalReset
) {
    val context = LocalContext.current
    val contextLabels = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<ConnectedService?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var showDataUse by remember { mutableStateOf(false) }
    var erase by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf("") }
    val service = selected
    val camera = remember(permissionRevision) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    val notifications = remember(permissionRevision) {
        androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    fun close() {
        if (!busy) {
            if (service == null) onClose() else selected = null
        }
    }
    if (erase) {
        fun cancelReset() {
            if (!busy) {
                erase = false
                confirmation = ""
                feedback = ""
            }
        }
        ScrollableFormDialog(
            onDismissRequest = ::cancelReset,
            title = { Text(contextLabels.getString(R.string.privacy_erase_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(contextLabels.getString(R.string.privacy_erase_android))
                    Text(contextLabels.getString(R.string.privacy_erase_scope))
                    Text(contextLabels.getString(R.string.privacy_erase_external))
                    TextButton(onClick = { cancelReset(); navigate(SettingsSectionKeys.BACKUP_RESTORE) },
                        enabled = !busy) { Text(contextLabels.getString(R.string.privacy_backup_first)) }
                    if (transferActive || syncing) Text(contextLabels.getString(R.string.privacy_wait_sync))
                    if (feedback.isNotBlank()) Text(feedback)
                    OutlinedTextField(value = confirmation, onValueChange = { confirmation = it },
                        enabled = !busy, singleLine = true, label = { Text(contextLabels.getString(R.string.privacy_enter_phrase)) },
                        modifier = Modifier.testTag("reset_phrase"))
                }
            },
            dismissButton = {
                TextButton(onClick = ::cancelReset, enabled = !busy,
                    modifier = Modifier.testTag("reset_cancel")) { Text(contextLabels.getString(R.string.privacy_cancel)) }
            },
            confirmButton = {
                Button(enabled = confirmation == "DELETE" && !busy && !transferActive && !syncing,
                    modifier = Modifier.testTag("reset_submit"), onClick = {
                        if (confirmation == "DELETE" && !busy && !transferActive && !syncing) {
                            busy = true
                            confirmation = ""
                            feedback = contextLabels.getString(R.string.privacy_wait_close)
                            scope.launch {
                                val started = try {
                                    clearLocal(context.applicationContext)
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Exception) {
                                    false
                                }
                                if (!started) {
                                    busy = false
                                    feedback = contextLabels.getString(R.string.privacy_reset_failure)
                                }
                            }
                        }
                    }) { Text(contextLabels.getString(R.string.privacy_erase_action)) }
            }
        )
        return
    }
    key(service) {
        ScrollableFormDialog(
            onDismissRequest = ::close,
            title = { Text(if (service == null) contextLabels.getString(R.string.privacy_title) else contextLabels.getString(R.string.privacy_disconnect_title, service.label(context))) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (feedback.isNotBlank()) Text(feedback)
                    if (service != null) {
                        Text(when (service) {
                            ConnectedService.Health -> contextLabels.getString(R.string.privacy_revoke_health)
                            ConnectedService.Bridge -> contextLabels.getString(R.string.privacy_revoke_bridge)
                            is ConnectedService.Model -> contextLabels.getString(R.string.privacy_revoke_model)
                            is ConnectedService.Tool -> contextLabels.getString(R.string.privacy_revoke_server)
                        })
                        Text(contextLabels.getString(R.string.privacy_local_logs))
                    } else {
                        Text(contextLabels.getString(R.string.privacy_local_scope))
                        TextButton(onClick = { showDataUse = !showDataUse }) {
                            Text(contextLabels.getString(if (showDataUse) R.string.privacy_hide_details else R.string.privacy_show_details))
                        }
                        if (showDataUse) {
                            for (detail in listOf(
                                R.string.privacy_record_use, R.string.privacy_optional_lookups,
                                R.string.privacy_external_features, R.string.privacy_data_migration
                            )) {
                                Text(contextLabels.getString(detail), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        for ((section, label) in listOf(
                            SettingsSectionKeys.BACKUP_RESTORE to contextLabels.getString(R.string.privacy_transfers),
                            SettingsSectionKeys.PRIVACY_LOCK to contextLabels.getString(if (locked) R.string.privacy_locked else R.string.privacy_unlocked),
                            SettingsSectionKeys.PERMISSIONS to contextLabels.getString(R.string.privacy_permissions),
                            SettingsSectionKeys.HEALTH_CONNECT to pluralStringResource(R.plurals.privacy_health_grants, healthGrants, healthGrants),
                            SettingsSectionKeys.AI_MODELS_BRIDGE to contextLabels.getString(R.string.privacy_manage)
                        )) {
                            TextButton({ navigate(section) }, Modifier.testTag("privacy_$section")) { Text(label) }
                        }
                        Text(contextLabels.getString(R.string.privacy_permissions_status,
                            contextLabels.getString(if (camera) R.string.privacy_allowed else R.string.privacy_off),
                            contextLabels.getString(if (notifications) R.string.privacy_allowed else R.string.privacy_off)))
                        Text(contextLabels.getString(R.string.privacy_connected), style = MaterialTheme.typography.titleMedium)
                        Text(contextLabels.getString(R.string.privacy_disclosure))
                        if (healthDisconnectPending) Text(contextLabels.getString(R.string.privacy_health_pending))
                        Text(contextLabels.getString(if (services.bridgeConfig.enabled) R.string.privacy_enabled else R.string.privacy_disabled))
                        val connections = buildList {
                            if (!healthDisconnectPending && healthGrants > 0) add(ConnectedService.Health)
                            if (services.bridgeConfig.enabled) add(ConnectedService.Bridge)
                            services.profiles.forEach { add(ConnectedService.Model(it.id, it.name)) }
                            services.externalMcpServers.forEach { add(ConnectedService.Tool(it.id, it.name)) }
                        }
                        for (item in connections) {
                            TextButton(onClick = { feedback = ""; selected = item },
                                enabled = item != ConnectedService.Health || !syncing) {
                                Text(contextLabels.getString(R.string.privacy_disconnect_action, item.label(context)))
                            }
                        }
                        Text(contextLabels.getString(R.string.privacy_delete_local), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { erase = true; feedback = "" },
                            modifier = Modifier.testTag("reset_open")) { Text(contextLabels.getString(R.string.privacy_review_delete)) }
                        Text(contextLabels.getString(R.string.privacy_app_storage))
                        TextButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)))
                            }.onFailure { feedback = contextLabels.getString(R.string.privacy_open_settings) }
                        }, modifier = Modifier.testTag("privacy_app_info")) { Text(contextLabels.getString(R.string.privacy_open_info)) }
                    }
                }
            },
            dismissButton = { if (service != null) TextButton(::close, enabled = !busy) { Text(contextLabels.getString(R.string.privacy_cancel)) } },
            confirmButton = {
                if (service == null) {
                    Button(::close) { Text(contextLabels.getString(R.string.privacy_done)) }
                } else {
                    Button(enabled = !busy, onClick = {
                        if (!busy) {
                            busy = true
                            scope.launch {
                                try {
                                    disconnect(service)
                                    selected = null
                                    feedback = if (service == ConnectedService.Health && android.os.Build.VERSION.SDK_INT >= 34) ""
                                    else contextLabels.getString(R.string.privacy_disconnect_done, service.label(context))
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Exception) {
                                    feedback = contextLabels.getString(R.string.privacy_disconnect_error)
                                } finally {
                                    busy = false
                                    refresh()
                                }
                            }
                        }
                    }) { Text(contextLabels.getString(R.string.privacy_disconnect)) }
                }
            }
        )
    }
}

// Android owns the clear-storage operation. Never approximate it by deleting live Room
// files or individual preferences, which could leave a partially reset installation.
private suspend fun requestLocalReset(context: Context): Boolean {
    val manager = context.getSystemService(ActivityManager::class.java) ?: return false
    return resetWithReminders(context) { manager.clearApplicationUserData() }
}

internal suspend fun resetWithReminders(context: Context, requestErase: () -> Boolean): Boolean =
    withContext(Dispatchers.IO) {
        val prefs = UserPreferencesRepository(context).preferencesFlow.first()
        val reminders = NotificationHelper(context)
        var started = false
        try {
            // Android can retain PendingIntent tokens after clearing storage. Cancel the
            // exact alarm identities while the custom reminder registry still exists.
            reminders.syncScheduledReminders(prefs.copy(notificationsEnabled = false))
            CoreMetricWidgetProvider.clearForLocalReset(context)
            started = requestErase()
            started
        } finally {
            if (!started) {
                CoreMetricWidgetProvider.resumeWidgetUpdates(context)
                reminders.syncScheduledReminders(prefs)
            }
        }
    }
