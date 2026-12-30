package app.rynpace.github

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.ApprovalStatus
import app.rynpace.github.data.ai.BridgeExposureMode
import app.rynpace.github.data.ai.BridgeIncomingRequest
import app.rynpace.github.data.ai.CoreMetricCloudTunnelClient
import app.rynpace.github.data.ai.DomainHandleValidator
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.workout.WeeklySplitScheduleCodec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL

/**
 * Layer 4 (Local HTTP/1.1 MCP & REST Bridge Server + Agent Approval Coordinator E2E Tests):
 * Starts a real LocalMcpRestBridgeServer on 127.0.0.1 and issues real HTTP/JSON-RPC requests
 * to verify auth gating, live Room reads, human-in-the-loop write approvals, and rejections.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoreMetricAiAndMcpBridgeE2ETest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repo: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var coordinator: AgentApprovalCoordinator
    private lateinit var server: LocalMcpRestBridgeServer
    private var port: Int = 0
    private val token = java.util.UUID.randomUUID().toString()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = UserPreferencesRepository(context)
        runBlocking { prefsRepo.setPendingAgentWritesJson("") }
        repo = CoreMetricRepository(db, FakeOpenFoodFactsApi(), prefsRepo)
        coordinator = AgentApprovalCoordinator(repo, prefsRepo)
        server = LocalMcpRestBridgeServer(repo, coordinator)

        port = ServerSocket(0).use { it.localPort }
        server.applyConfig(
            LocalBridgeConfig(
                enabled = true,
                bindLan = false,
                port = port,
                bearerToken = token,
                requireApprovalForWrites = true
            )
        )
        assertTrue("Bridge server should be running on port $port", server.runtimeState.value.isRunning)
    }

    @After
    fun tearDown() {
        server.stop()
        db.close()
    }

    private fun httpRequest(
        method: String,
        path: String,
        authHeader: String? = "Bearer $token",
        body: String? = null
    ): Pair<Int, String> {
        val conn = (URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 4000
            readTimeout = 4000
            if (authHeader != null) setRequestProperty("Authorization", authHeader)
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return code to text
    }

    @Test
    fun restBridge_enforcesBearerAuthAndServesLiveReads() = runBlocking {
        // Public health route requires no auth
        val (healthCode, healthBody) = httpRequest("GET", "/api/v1/health", authHeader = null)
        assertEquals(200, healthCode)
        assertEquals("ok", JSONObject(healthBody).getString("status"))

        // Missing or wrong token returns 401
        val (unauthCode, _) = httpRequest("GET", "/api/v1/summary/today", authHeader = null)
        assertEquals(401, unauthCode)
        val (wrongCode, _) = httpRequest("GET", "/api/v1/summary/today", authHeader = "Bearer wrong_token")
        assertEquals(401, wrongCode)

        // Seed today's food & water, then verify live REST summary reflects it
        val today = CoreMetricDomain.todayDateKey()
        repo.addFoodLog(
            FoodLogEntity(
                dateKey = today,
                mealSlot = "LUNCH",
                name = "Chicken Rice Bowl",
                servingGrams = 300.0,
                calories = 620.0,
                proteinG = 48.0,
                carbsG = 70.0,
                fatG = 14.0
            )
        )
        repo.addHydration(today, 750)

        val (sumCode, sumBody) = httpRequest("GET", "/api/v1/summary/today")
        assertEquals(200, sumCode)
        val sumJson = JSONObject(sumBody)
        assertEquals(620, sumJson.getInt("caloriesConsumed"))
        assertEquals(48, sumJson.getInt("proteinG"))
        assertEquals(750, sumJson.getInt("waterMl"))

        // OpenAPI spec endpoint
        val (specCode, specBody) = httpRequest("GET", "/api/v1/openapi.json")
        assertEquals(200, specCode)
        assertEquals("3.0.3", JSONObject(specBody).getString("openapi"))
    }

    @Test
    fun mcpAndRestWrites_gateBehindApprovalCoordinatorAndCommitOnlyWhenApproved() = runBlocking {
        val today = CoreMetricDomain.todayDateKey()

        // 1) MCP initialize + tools/list
        val (initCode, initBody) = httpRequest(
            "POST",
            "/mcp",
            body = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}"""
        )
        assertEquals(200, initCode)
        assertEquals("Rynpace", JSONObject(initBody).getJSONObject("result").getJSONObject("serverInfo").getString("name"))

        val (listCode, listBody) = httpRequest(
            "POST",
            "/mcp",
            body = """{"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}"""
        )
        assertEquals(200, listCode)
        assertEquals(12, JSONObject(listBody).getJSONObject("result").getJSONArray("tools").length())

        // 2) REST write POST /api/v1/logs/water -> must queue as 202 pending_approval without mutating Room!
        val (waterCode, waterBody) = httpRequest(
            "POST",
            "/api/v1/logs/water",
            body = """{"amountMl":500,"dateKey":"$today"}"""
        )
        assertEquals(202, waterCode)
        val waterApprovalId = JSONObject(waterBody).getString("approvalId")
        assertTrue("Room hydration must remain empty before approval", repo.observeHydrationForDate(today).first().isEmpty())
        assertEquals(1, coordinator.pendingWrites.value.size)

        // Approve write -> Room now has 500 mL & REST approval status returns APPROVED
        val approveRes = coordinator.approveWrite(waterApprovalId)
        assertTrue(approveRes.isSuccess)
        assertEquals(500, repo.observeHydrationForDate(today).first().sumOf { it.amountMl })

        val (statusCode, statusBody) = httpRequest("GET", "/api/v1/approvals/$waterApprovalId")
        assertEquals(200, statusCode)
        assertEquals("APPROVED", JSONObject(statusBody).getString("status"))

        // 3) MCP propose_log_food -> reject -> Room must remain untouched
        val mcpFoodReq = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", 3)
            .put("method", "tools/call")
            .put(
                "params",
                JSONObject()
                    .put("name", "propose_log_food")
                    .put(
                        "arguments",
                        JSONObject()
                            .put("name", "Protein Shake")
                            .put("calories", 220)
                            .put("proteinG", 35)
                            .put("mealSlot", "SNACKS")
                    )
            )
            .toString()
        val (mcpFoodCode, mcpFoodBody) = httpRequest("POST", "/mcp", body = mcpFoodReq)
        assertEquals(200, mcpFoodCode)
        val toolText = JSONObject(mcpFoodBody)
            .getJSONObject("result")
            .getJSONArray("content")
            .getJSONObject(0)
            .getString("text")
        val foodApprovalId = JSONObject(toolText).getString("approvalId")

        coordinator.rejectWrite(foodApprovalId)
        assertEquals(ApprovalStatus.REJECTED, coordinator.getWriteStatus(foodApprovalId)?.status)
        assertTrue("Rejected food write must NOT be persisted in Room", repo.observeFoodLogsForDate(today).first().isEmpty())
    }

    @Test
    fun approvalCoordinator_commitsTomorrowMealPlanWithGroceriesAndWeeklySplit() = runBlocking {
        val tomorrow = CoreMetricDomain.shiftDateKey(CoreMetricDomain.todayDateKey(), 1)
        val mealPlanPayload = JSONObject()
            .put("dateKey", tomorrow)
            .put(
                "items",
                JSONArray()
                    .put(JSONObject().put("name", "Egg White Omelette").put("mealSlot", "BREAKFAST").put("calories", 340).put("proteinG", 32))
                    .put(JSONObject().put("name", "Grilled Chicken Salad").put("mealSlot", "LUNCH").put("calories", 520).put("proteinG", 46))
            )
            .put("groceries", JSONArray().put("Eggs").put("Spinach").put("Chicken Breast"))
            .toString()

        val queuedPlan = coordinator.enqueueWrite(
            source = "AI Meal Plan",
            actionType = PendingWriteActionType.LOG_FOOD,
            title = "Tomorrow High-Protein Plan",
            summary = "2 meals",
            payloadJson = mealPlanPayload
        )
        assertTrue(coordinator.approveWrite(queuedPlan.id).isSuccess)

        val tomorrowFoods = repo.observeFoodLogsForDate(tomorrow).first()
        assertEquals(2, tomorrowFoods.size)
        // LOG_FOOD must NOT silently mutate groceries even if a payload includes a groceries field (#170)
        assertTrue(repo.observeGroceryItems().first().isEmpty())

        // Grocery additions must be explicitly proposed and approved via ADD_GROCERY_ITEMS (#170)
        val groceryPayload = JSONObject()
            .put("items", JSONArray().put("Eggs").put("Spinach").put("Chicken Breast"))
            .put("quantityLabel", "Tomorrow's AI Plan")
            .toString()
        val queuedGroceries = coordinator.enqueueWrite(
            source = "AI Meal Plan",
            actionType = PendingWriteActionType.ADD_GROCERY_ITEMS,
            title = "Add 3 Grocery Items",
            summary = "Adds Eggs, Spinach, Chicken Breast",
            payloadJson = groceryPayload
        )
        assertTrue(coordinator.approveWrite(queuedGroceries.id).isSuccess)
        val groceries = repo.observeGroceryItems().first()
        assertEquals(3, groceries.size)
        assertTrue(groceries.any { it.name == "Spinach" && it.aisle == "Produce" })

        // Weekly split apply
        val splitPayload = JSONObject().put(
            "days",
            JSONArray()
                .put(
                    JSONObject()
                        .put("dayOfWeek", "Mon")
                        .put("routineName", "Upper Power")
                        .put("splitTag", "AI Split")
                        .put("isRestDay", false)
                        .put("exercises", JSONArray().put(JSONObject().put("name", "Barbell Bench Press").put("muscleGroup", "Chest").put("targetSets", 4)))
                )
                .put(
                    JSONObject()
                        .put("dayOfWeek", "Tue")
                        .put("routineName", "Rest")
                        .put("isRestDay", true)
                )
        ).toString()

        val queuedSplit = coordinator.enqueueWrite(
            source = "AI Split Architect",
            actionType = PendingWriteActionType.APPLY_WEEKLY_SPLIT,
            title = "4-Day Upper/Lower",
            summary = "Mon Upper Power, Tue Rest",
            payloadJson = splitPayload
        )
        assertTrue(coordinator.approveWrite(queuedSplit.id).isSuccess)
        val schedule = WeeklySplitScheduleCodec.decode(prefsRepo.preferencesFlow.first().weeklySplitScheduleJson)
        assertEquals("Upper Power", schedule["Mon"])
        assertEquals("Rest", schedule["Tue"])
        assertFalse(repo.observeRoutines().first().isEmpty())
    }

    @Test
    fun dynamicDomainValidator_enforcesRfc1123AndBlocksReservedAndMetadataHosts() {
        assertEquals("frank", DomainHandleValidator.validateHandle("  Frank ").getOrThrow())
        assertEquals("frank-fit", DomainHandleValidator.validateHandle("Frank Fit!").getOrThrow())
        assertTrue(DomainHandleValidator.validateHandle("ab").isFailure)
        assertTrue(DomainHandleValidator.validateHandle("www").isFailure)
        assertTrue(DomainHandleValidator.validateHandle("api").isFailure)
        assertTrue(DomainHandleValidator.validateHandle("relay").isFailure)

        assertEquals("coremetric.io", DomainHandleValidator.validateBaseDomain("https://CoreMetric.io/mcp").getOrThrow())
        assertTrue(DomainHandleValidator.validateBaseDomain("localhost").isFailure)
        assertTrue(DomainHandleValidator.validateBaseDomain("169.254.169.254").isFailure)

        assertTrue(DomainHandleValidator.validateRelayGatewayUrl("wss://relay.coremetric.io/v1/tunnel/connect").isSuccess)
        assertTrue(DomainHandleValidator.validateRelayGatewayUrl("ws://127.0.0.1:9000/connect", allowLocalWs = true).isSuccess)
        assertTrue(DomainHandleValidator.validateRelayGatewayUrl("ws://relay.coremetric.io/v1/tunnel/connect").isFailure)
        assertTrue(DomainHandleValidator.validateRelayGatewayUrl("wss://169.254.169.254/latest").isFailure)
    }

    @Test
    fun dynamicUserDomain_routesFrankCoremetricIoWithZeroDbHandshakeAndHostGuard() = runBlocking {
        val dynamicConfig = LocalBridgeConfig(
            enabled = true,
            bindLan = false,
            port = port,
            bearerToken = token,
            requireApprovalForWrites = true,
            exposureMode = BridgeExposureMode.CLOUD_DOMAIN,
            usernameHandle = "frank",
            baseDomain = "coremetric.io",
            relayGatewayUrl = "ws://127.0.0.1:1", // Local unreachable port for deterministic test without internet call
            enforceHostHeader = true
        )
        assertEquals("frank.coremetric.io", dynamicConfig.publicDomain)
        assertEquals("https://frank.coremetric.io/mcp", dynamicConfig.publicMcpUrl)
        assertEquals("https://frank.coremetric.io/api/v1", dynamicConfig.publicRestBaseUrl)

        server.applyConfig(dynamicConfig)
        assertEquals("https://frank.coremetric.io/mcp", server.runtimeState.value.mcpEndpointUrl)
        assertEquals("https://frank.coremetric.io/api/v1", server.runtimeState.value.restBaseUrl)

        // Strict Host header guard blocks mismatched public subdomain (421)
        val wrongHostResp = server.dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "GET",
                path = "/api/v1/health",
                headers = mapOf("x-forwarded-host" to "alice.coremetric.io"),
                body = ""
            )
        )
        assertEquals(421, wrongHostResp.statusCode)

        // Matching Host header serves minimal unauthenticated health without internal config leakage (#169)
        val okHealthResp = server.dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "GET",
                path = "/api/v1/health",
                headers = mapOf("x-forwarded-host" to "frank.coremetric.io"),
                body = ""
            )
        )
        assertEquals(200, okHealthResp.statusCode)
        val healthJson = JSONObject(okHealthResp.body)
        assertEquals("ok", healthJson.getString("status"))
        assertEquals("on_device_only", healthJson.getString("storageMode"))
        assertFalse(healthJson.has("domain"))
        assertFalse(healthJson.has("mcpEndpoint"))

        // Authenticated health request returns active domain metadata
        val authHealthResp = server.dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "GET",
                path = "/api/v1/health",
                headers = mapOf(
                    "x-forwarded-host" to "frank.coremetric.io",
                    "authorization" to "Bearer $token"
                ),
                body = ""
            )
        )
        assertEquals(200, authHealthResp.statusCode)
        val authHealthJson = JSONObject(authHealthResp.body)
        assertEquals("frank.coremetric.io", authHealthJson.getString("domain"))
        assertEquals("on_device_only", authHealthJson.getString("storageMode"))

        val openApiResp = server.dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "GET",
                path = "/api/v1/openapi.json",
                headers = mapOf(
                    "x-forwarded-host" to "frank.coremetric.io",
                    "authorization" to "Bearer $token"
                ),
                body = ""
            )
        )
        assertEquals(200, openApiResp.statusCode)
        val serverUrl = JSONObject(openApiResp.body).getJSONArray("servers").getJSONObject(0).getString("url")
        assertEquals("https://frank.coremetric.io", serverUrl)

        // Self-test verifies on-device MCP + REST routing end-to-end
        val selfTest = server.runSelfTest()
        assertTrue(selfTest.isSuccess)
        assertTrue(selfTest.getOrThrow().contains("frank.coremetric.io"))
        assertTrue(selfTest.getOrThrow().contains("12 MCP tools"))

        // Tunnel registration payload never exposes the raw Bearer token (only SHA-256 fingerprint)
        val handshake = CoreMetricCloudTunnelClient.buildRegistrationPayload("frank", "frank.coremetric.io", token)
        assertFalse("Handshake must never send raw Bearer token", handshake.contains(token))
        assertTrue(handshake.contains("on_device_only"))
        assertTrue(handshake.contains("frank.coremetric.io"))

        // MCP Client JSON snippet targets frank.coremetric.io/mcp
        val mcpSnippet = LocalMcpRestBridgeServer.buildMcpClientConfigSnippet(
            endpointUrl = dynamicConfig.publicMcpUrl,
            bearerToken = token,
            serverKey = "coremetric-frank"
        )
        assertTrue(mcpSnippet.contains("https://frank.coremetric.io/mcp"))
        assertTrue(mcpSnippet.contains("coremetric-frank"))
    }
}

