package app.rynpace.github

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.BridgeIncomingRequest
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.ScopedBridgeToken
import app.rynpace.github.data.ai.UnifiedAiProviderClient
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.GroceryItemEntity
import app.rynpace.github.data.local.InjuryPainLogEntity
import app.rynpace.github.data.local.MobilityRomLogEntity
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.HealthConnectWeightMeasurement
import app.rynpace.github.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * regression tests covering:
 * - #267 O(1) primary-key takeAndDelete* Room operations & batched Health Connect weight transaction
 * - #268 MCP Streamable HTTP 2025-11-25 negotiation, RFC 9728 discovery, prompts/templates,
 *        dateKey validation, per-client scoped tokens, and Gemini modelId path sanitization
 * - #269 Health Connect minimum-scope readPermissions vs lazy writePermissions split
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArchitectureAndProtocolRegressionTest {

    private fun newDb(): CoreMetricDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @Test
    fun primaryKeyTakeAndDeleteHelpersAndBatchedHealthConnectWeightsWork() = runBlocking {
        val db = newDb()
        try {
            val repo = CoreMetricRepository(db, OpenFoodFactsApi.create())
            val groceryId = db.nutritionDao().upsertGroceryItem(GroceryItemEntity(name = "Oats", quantityLabel = "500 g"))
            val removedGrocery = repo.takeAndDeleteGroceryItem(groceryId)
            assertNotNull(removedGrocery)
            assertEquals("Oats", removedGrocery!!.name)
            assertNull(db.nutritionDao().getGroceryItemByIdOnce(groceryId))

            val bioId = repo.addBiometricLog(BiometricLogEntity(dateKey = "2026-12-28", weightKg = 78.5))
            val removedBio = repo.takeAndDeleteBiometricLog(bioId)
            assertNotNull(removedBio)
            assertEquals(78.5, removedBio!!.weightKg ?: 0.0, 0.001)

            val injuryId = repo.saveInjuryLog(
                InjuryPainLogEntity(dateKey = "2026-12-28", bodyRegion = "Knee", painScale = 3, notes = "Mild", active = true)
            )
            assertNotNull(repo.takeAndDeleteInjuryLog(injuryId))

            val romId = repo.addMobilityRomLog(
                MobilityRomLogEntity(dateKey = "2026-12-28", jointMetric = "Overhead Reach", scoreValue = 175.0)
            )
            assertNotNull(repo.takeAndDeleteMobilityRomLog(romId))

            repo.upsertHealthConnectWeights(
                listOf(
                    HealthConnectWeightMeasurement(
                        recordId = "hc-1",
                        weightKg = 78.2,
                        measuredAtEpochMs = 1_000L,
                        zoneOffsetSeconds = null,
                        localDateKey = "2026-12-27"
                    ),
                    HealthConnectWeightMeasurement(
                        recordId = "hc-2",
                        weightKg = 77.9,
                        measuredAtEpochMs = 2_000L,
                        zoneOffsetSeconds = null,
                        localDateKey = "2026-12-28"
                    )
                )
            )
            val biometrics = repo.getAllBiometricsOnce()
            assertEquals(2, biometrics.size)
        } finally {
            db.close()
        }
    }

    @Test
    fun mcpStreamableHttp20251125NegotiationDiscoveryAndScopedTokensWork() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = newDb()
        try {
            val repo = CoreMetricRepository(db, OpenFoodFactsApi.create())
            val prefsRepo = UserPreferencesRepository(context)
            val coordinator = AgentApprovalCoordinator(repo, prefsRepo)
            val server = LocalMcpRestBridgeServer(repo, coordinator)
            val ownerToken = "cm_live_owner_token_0123456789abcdef"
            server.applyConfig(LocalBridgeConfig(enabled = false, bearerToken = ownerToken))

            // 1. RFC 9728 /.well-known/oauth-protected-resource discovery (unauthenticated)
            val discovery = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "GET",
                    path = "/.well-known/oauth-protected-resource",
                    headers = mapOf("Host" to "127.0.0.1:8787"),
                    body = ""
                )
            )
            assertEquals(200, discovery.statusCode)
            val discoveryJson = JSONObject(discovery.body)
            assertTrue(discoveryJson.getJSONArray("scopes_supported").toString().contains("read:nutrition"))
            assertTrue(discoveryJson.getJSONArray("mcp_protocol_versions_supported").toString().contains("2025-11-25"))

            // 2. MCP 2025-11-25 protocol negotiation
            val initResp = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "POST",
                    path = "/mcp",
                    headers = mapOf(
                        "Host" to "127.0.0.1:8787",
                        "Authorization" to "Bearer $ownerToken"
                    ),
                    body = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25"}}"""
                )
            )
            assertEquals(200, initResp.statusCode)
            assertEquals("2025-11-25", JSONObject(initResp.body).getJSONObject("result").getString("protocolVersion"))
            assertEquals("2025-11-25", initResp.headers["MCP-Protocol-Version"])
            val sessionId = initResp.headers["Mcp-Session-Id"]!!

            // 3. prompts/list & resources/templates/list
            val promptsResp = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "POST",
                    path = "/mcp",
                    headers = mapOf(
                        "Host" to "127.0.0.1:8787",
                        "Authorization" to "Bearer $ownerToken",
                        "Mcp-Session-Id" to sessionId
                    ),
                    body = """{"jsonrpc":"2.0","id":2,"method":"prompts/list"}"""
                )
            )
            assertEquals(200, promptsResp.statusCode)
            assertTrue(JSONObject(promptsResp.body).getJSONObject("result").getJSONArray("prompts").length() >= 2)

            val templatesResp = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "POST",
                    path = "/mcp",
                    headers = mapOf(
                        "Host" to "127.0.0.1:8787",
                        "Authorization" to "Bearer $ownerToken",
                        "Mcp-Session-Id" to sessionId
                    ),
                    body = """{"jsonrpc":"2.0","id":3,"method":"resources/templates/list"}"""
                )
            )
            assertEquals(200, templatesResp.statusCode)
            assertEquals(
                "rynpace://nutrition/{dateKey}",
                JSONObject(templatesResp.body)
                    .getJSONObject("result")
                    .getJSONArray("resourceTemplates")
                    .getJSONObject(0)
                    .getString("uriTemplate")
            )

            // 4. Scoped read-only client token cannot invoke propose:write tools
            val readOnlyToken = "cm_scoped_readonly_0123456789abcdef"
            server.registerScopedToken(
                ScopedBridgeToken(
                    clientId = "analytics-reader",
                    label = "Analytics Reader",
                    token = readOnlyToken,
                    scopes = setOf("read:summary")
                )
            )
            val summaryAllowed = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "GET",
                    path = "/api/v1/summary/today",
                    headers = mapOf("Host" to "127.0.0.1:8787", "Authorization" to "Bearer $readOnlyToken"),
                    body = ""
                )
            )
            assertEquals(200, summaryAllowed.statusCode)

            val writeDenied = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "POST",
                    path = "/mcp",
                    headers = mapOf("Host" to "127.0.0.1:8787", "Authorization" to "Bearer $readOnlyToken"),
                    body = """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"propose_log_water","arguments":{"amountMl":500}}}"""
                )
            )
            assertEquals(403, writeDenied.statusCode)
            assertTrue(server.revokeScopedToken("analytics-reader"))
            assertFalse(server.revokeScopedToken("analytics-reader"))
        } finally {
            db.close()
        }
    }

    @Test
    fun geminiModelIdPathSanitizerRejectsPathTraversalAndQueryInjection() {
        assertEquals("gemini-2.5-flash", UnifiedAiProviderClient.sanitizeModelIdForPath("models/gemini-2.5-flash"))
        assertEquals("gpt-5.1-mini", UnifiedAiProviderClient.sanitizeModelIdForPath("gpt-5.1-mini"))

        val malicious = listOf("../admin", "gemini?key=leak", "gemini#frag", "models/../../etc/passwd", "  ")
        for (bad in malicious) {
            val res = runCatching { UnifiedAiProviderClient.sanitizeModelIdForPath(bad) }
            assertTrue("Expected malicious modelId '$bad' to be rejected", res.isFailure)
        }
    }

    @Test
    fun healthConnectManagerSplitsReadAndLazyWritePermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = HealthConnectManager(context)
        assertEquals(5, manager.readPermissions.size)
        assertEquals(2, manager.writePermissions.size)
        assertEquals(manager.requiredPermissions, manager.readPermissions + manager.writePermissions)
        assertEquals(manager.readPermissions, manager.permissionsForConnect(includeWrite = false))
        assertEquals(manager.requiredPermissions, manager.permissionsForConnect(includeWrite = true))
    }
}
