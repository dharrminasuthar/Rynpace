package app.rynpace.github.data.ai

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.rynpace.github.MainActivity
import app.rynpace.github.R
import app.rynpace.github.data.CoreMetricAppGraph
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.widget.CoreMetricWidgetProvider
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * App-process holder for the on-device MCP/REST bridge and approval coordinator so
 * active sessions and pending approval queues survive Activity backgrounding & configuration changes.
 */
object CoreMetricBridgeProcessHost {
    @Volatile
    private var approvalCoordinator: AgentApprovalCoordinator? = null

    @Volatile
    private var bridgeServer: LocalMcpRestBridgeServer? = null

    private val stopScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            Log.w("CoreMetricBridgeHost", "Async bridge stop failed", throwable)
        }
    )

    @Synchronized
    fun getOrCreateCoordinator(
        appContext: Context,
        repository: CoreMetricRepository,
        prefsRepo: UserPreferencesRepository,
        externalMcpClient: ExternalMcpClient? = null,
        externalServersProvider: (suspend () -> List<ExternalMcpServerConfig>)? = null
    ): AgentApprovalCoordinator {
        val appCtx = appContext.applicationContext
        val client = externalMcpClient ?: ExternalMcpClient()
        val provider = externalServersProvider ?: {
            CoreMetricAppGraph.getInstance(appCtx).aiVaultRepository.vaultFlow.first().externalMcpServers
        }
        return approvalCoordinator ?: AgentApprovalCoordinator(
            repository = repository,
            prefsRepo = prefsRepo,
            onDataMutated = { CoreMetricWidgetProvider.requestWidgetUpdate(appCtx) },
            externalMcpClient = client,
            externalServersProvider = provider
        ).also { approvalCoordinator = it }
    }

    @Synchronized
    fun getOrCreateBridgeServer(
        appContext: Context,
        repository: CoreMetricRepository,
        prefsRepo: UserPreferencesRepository,
        externalMcpClient: ExternalMcpClient? = null,
        externalServersProvider: (suspend () -> List<ExternalMcpServerConfig>)? = null,
        baseHttpClient: OkHttpClient? = null
    ): LocalMcpRestBridgeServer {
        val coordinator = getOrCreateCoordinator(
            appContext = appContext,
            repository = repository,
            prefsRepo = prefsRepo,
            externalMcpClient = externalMcpClient,
            externalServersProvider = externalServersProvider
        )
        return bridgeServer ?: LocalMcpRestBridgeServer(
            repository = repository,
            approvalCoordinator = coordinator,
            baseHttpClient = baseHttpClient
        ).also { bridgeServer = it }
    }

    @Synchronized
    fun activeBridgeServerOrNull(): LocalMcpRestBridgeServer? = bridgeServer

    fun stopActiveBridgeAsync() {
        val server = activeBridgeServerOrNull() ?: return
        stopScope.launch {
            runCatching { server.stop() }
        }
    }

    @Synchronized
    internal fun resetForTest() {
        bridgeServer?.stop()
        bridgeServer = null
        approvalCoordinator = null
    }
}

/**
 * A dataSync foreground service that keeps the user-enabled
 * on-device MCP / Dynamic Domain AI bridge alive while the user switches to
 * ChatGPT, Claude, or Gemini on their phone.
 */
open class CoreMetricBridgeService : Service() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(
        serviceJob + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            Log.w(TAG, "Bridge foreground service recovery failed", throwable)
        }
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopBridgeSession(persistDisabled = true)
            return START_NOT_STICKY
        }
        val isProcessRestart = intent == null
        val endpointLabel = intent?.getStringExtra(EXTRA_ENDPOINT_LABEL)
            ?.takeIf { it.isNotBlank() }
            ?: if (isProcessRestart) "Restoring Rynpace AI bridge..." else "Listening locally for subscribed AI connectors"
        ensureChannel()
        val notification = buildNotification(endpointLabel)
        startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )

        if (isProcessRestart || CoreMetricBridgeProcessHost.activeBridgeServerOrNull() == null) {
            restoreBridgeFromVault()
        }
        // START_NOT_STICKY prevents silent OS background restarts on Android 12+/15+
        // after timeout or process death (#260).
        return START_NOT_STICKY
    }

    // Android 15+ gives a dataSync service only a few seconds to exit after
    // exhausting its background budget. End this session without deleting settings.
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopBridgeSession(persistDisabled = false)
    }

    private fun stopBridgeSession(persistDisabled: Boolean) {
        serviceJob.cancelChildren()
        if (persistDisabled) {
            // Persist enabled=false so the UI toggle and restart recovery stay synchronized.
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val appGraph = CoreMetricAppGraph.getInstance(applicationContext)
                    val current = appGraph.aiVaultRepository.getVaultOnce().bridgeConfig
                    if (current.enabled) {
                        appGraph.aiVaultRepository.saveBridgeConfig(current.copy(enabled = false))
                    }
                } catch (_: Throwable) {
                    // Best-effort persistence during service shutdown.
                }
            }
        }
        stopSelf()
        try {
            CoreMetricBridgeProcessHost.activeBridgeServerOrNull()?.stop()
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun restoreBridgeFromVault() {
        val appGraph = CoreMetricAppGraph.getInstance(applicationContext)
        serviceScope.launch {
            val bridgeConfig = appGraph.aiVaultRepository.vaultFlow.first().bridgeConfig
            if (!bridgeConfig.enabled) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return@launch
            }
            val server = appGraph.localMcpRestBridgeServer
            // stop() also synchronizes on the server. A delayed vault read must
            // never recreate the listener or notification after a timeout.
            synchronized(server) {
                ensureActive()
                server.applyConfig(bridgeConfig)
                val canNotify = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        this@CoreMetricBridgeService,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                if (canNotify) {
                    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    val restoredLabel = if (bridgeConfig.exposureMode == BridgeExposureMode.CLOUD_DOMAIN && bridgeConfig.publicMcpUrl.isNotBlank()) {
                        bridgeConfig.publicMcpUrl
                    } else {
                        "http://127.0.0.1:${bridgeConfig.port}/mcp"
                    }
                    try {
                        manager?.notify(NOTIFICATION_ID, buildNotification(restoredLabel))
                    } catch (_: SecurityException) {
                        // Ignore if notification permission was revoked concurrently.
                    }
                }
            }
        }
    }

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "On-Device AI Bridge",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps Rynpace's local MCP & Dynamic Domain bridge active while switching to external AI apps."
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(endpointLabel: String): Notification {
        val launchIntent = Intent(this, app.rynpace.github.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, app.rynpace.github.data.ai.CoreMetricBridgeService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            NOTIFICATION_ID + 1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_coremetric)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentTitle("Rynpace AI Bridge Active")
            .setContentText(endpointLabel)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent)
            .addAction(0, "Stop", stopPendingIntent)
            .build()
    }

    companion object {
        private const val TAG = "CoreMetricBridgeSvc"
        private const val CHANNEL_ID = "coremetric_ai_bridge_service"
        private const val NOTIFICATION_ID = 6201
        private const val ACTION_START = "app.rynpace.github.data.ai.ACTION_BRIDGE_START"
        private const val ACTION_STOP = "app.rynpace.github.data.ai.ACTION_BRIDGE_STOP"
        private const val EXTRA_ENDPOINT_LABEL = "extra_endpoint_label"

        fun start(context: Context, endpointLabel: String) {
            runCatching {
                val appContext = context.applicationContext
                val intent = Intent(appContext, app.rynpace.github.data.ai.CoreMetricBridgeService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_ENDPOINT_LABEL, endpointLabel)
                }
                ContextCompat.startForegroundService(appContext, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val appContext = context.applicationContext
                appContext.stopService(Intent(appContext, app.rynpace.github.data.ai.CoreMetricBridgeService::class.java))
                CoreMetricBridgeProcessHost.stopActiveBridgeAsync()
            }
        }
    }
}
