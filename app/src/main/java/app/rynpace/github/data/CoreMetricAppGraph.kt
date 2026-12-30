package app.rynpace.github.data

import android.content.Context
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AiCoachOrchestrator
import app.rynpace.github.data.ai.AiVaultRepository
import app.rynpace.github.data.ai.CoreMetricBridgeProcessHost
import app.rynpace.github.data.ai.ExternalMcpClient
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.UnifiedAiProviderClient
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.network.IntegrationTransportPolicy
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.platform.VibrationAlertHelper
import app.rynpace.github.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient

/**
 * Process-scoped dependency container shared across [app.rynpace.github.MainActivity],
 * [app.rynpace.github.data.ai.CoreMetricBridgeService], and background entry points.
 *
 * Centralizes:
 * - One shared base [OkHttpClient] (reusing connection pool and dispatcher across
 *   OpenFoodFacts, AI providers, External MCP, and the WSS cloud relay via `.newBuilder()`
 *   while preserving distinct timeout and redirect/TLS security policies).
 * - Shared singleton instances of repositories, Room database, AI vault, and bridge runtime
 *   so Activities and Services never build duplicate graphs or fight over lifecycle ownership.
 */
class CoreMetricAppGraph private constructor(
    private val appContext: Context
) {
    /**
     * Root OkHttpClient owning the shared [okhttp3.ConnectionPool] and [okhttp3.Dispatcher].
     * All feature-specific clients derive from this instance via `newBuilder()`.
     */
    val sharedOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder().build()
    }

    val database: CoreMetricDatabase by lazy {
        CoreMetricDatabase.getInstance(appContext)
    }

    val preferencesRepository: UserPreferencesRepository by lazy {
        UserPreferencesRepository(appContext)
    }

    val openFoodFactsApi: OpenFoodFactsApi by lazy {
        OpenFoodFactsApi.create(customClient = sharedOkHttpClient)
    }

    val repository: CoreMetricRepository by lazy {
        CoreMetricRepository(
            database = database,
            openFoodFactsApi = openFoodFactsApi,
            prefsRepo = preferencesRepository
        )
    }

    val notificationHelper: NotificationHelper by lazy {
        NotificationHelper(appContext)
    }

    val vibrationAlertHelper: VibrationAlertHelper by lazy {
        VibrationAlertHelper(appContext)
    }

    val healthConnectManager: HealthConnectManager by lazy {
        HealthConnectManager(appContext)
    }

    val stepSensorManagerLazy: Lazy<StepSensorManager> = lazy {
        StepSensorManager(appContext)
    }

    val stepSensorManager: StepSensorManager
        get() = stepSensorManagerLazy.value

    fun stepSensorManagerIfInitialized(): StepSensorManager? =
        if (stepSensorManagerLazy.isInitialized()) stepSensorManagerLazy.value else null

    val aiVaultRepository: AiVaultRepository by lazy {
        AiVaultRepository(appContext)
    }

    val aiProviderHttpClient: OkHttpClient by lazy {
        IntegrationTransportPolicy.newAuthenticatedClient(
            connectTimeoutSec = 20,
            readTimeoutSec = 90,
            writeTimeoutSec = 30,
            baseClient = sharedOkHttpClient
        )
    }

    val aiProviderClient: UnifiedAiProviderClient by lazy {
        UnifiedAiProviderClient(
            httpClient = aiProviderHttpClient,
            transferReview = app.rynpace.github.data.ai.AiTransferReview()
        )
    }

    val externalMcpHttpClient: OkHttpClient by lazy {
        IntegrationTransportPolicy.newAuthenticatedClient(
            connectTimeoutSec = 15,
            readTimeoutSec = 45,
            writeTimeoutSec = 30,
            baseClient = sharedOkHttpClient
        )
    }

    val externalMcpClient: ExternalMcpClient by lazy {
        ExternalMcpClient(httpClient = externalMcpHttpClient)
    }

    val agentApprovalCoordinator: AgentApprovalCoordinator by lazy {
        CoreMetricBridgeProcessHost.getOrCreateCoordinator(
            appContext = appContext,
            repository = repository,
            prefsRepo = preferencesRepository,
            externalMcpClient = externalMcpClient,
            externalServersProvider = { aiVaultRepository.vaultFlow.first().externalMcpServers }
        )
    }

    val localMcpRestBridgeServerLazy: Lazy<LocalMcpRestBridgeServer> = lazy {
        CoreMetricBridgeProcessHost.getOrCreateBridgeServer(
            appContext = appContext,
            repository = repository,
            prefsRepo = preferencesRepository,
            externalMcpClient = externalMcpClient,
            externalServersProvider = { aiVaultRepository.vaultFlow.first().externalMcpServers },
            baseHttpClient = sharedOkHttpClient
        )
    }

    val localMcpRestBridgeServer: LocalMcpRestBridgeServer
        get() = localMcpRestBridgeServerLazy.value

    fun activeBridgeServerOrNull(): LocalMcpRestBridgeServer? =
        if (localMcpRestBridgeServerLazy.isInitialized()) {
            localMcpRestBridgeServerLazy.value
        } else {
            CoreMetricBridgeProcessHost.activeBridgeServerOrNull()
        }

    val aiCoachOrchestrator: AiCoachOrchestrator by lazy {
        AiCoachOrchestrator(
            context = appContext,
            repository = repository,
            providerClient = aiProviderClient,
            externalMcpClient = externalMcpClient,
            approvalCoordinator = agentApprovalCoordinator
        )
    }

    companion object {
        @Volatile
        private var INSTANCE: CoreMetricAppGraph? = null

        fun getInstance(context: Context): CoreMetricAppGraph {
            val appCtx = context.applicationContext ?: context
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: CoreMetricAppGraph(appCtx).also { INSTANCE = it }
            }
        }

        @Synchronized
        internal fun resetForTest() {
            INSTANCE?.activeBridgeServerOrNull()?.stop()
            INSTANCE = null
            CoreMetricBridgeProcessHost.resetForTest()
        }
    }
}
