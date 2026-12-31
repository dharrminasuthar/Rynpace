package app.rynpace.github

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AiActionProposalParser
import app.rynpace.github.data.ai.AiCoachOrchestrator
import app.rynpace.github.data.ai.AiContextOptions
import app.rynpace.github.data.ai.AiMessageRole
import app.rynpace.github.data.ai.AiProposalChannelOptions
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiProviderRequestAdapter
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.AiRequestMessage
import app.rynpace.github.data.ai.AiTransferReview
import app.rynpace.github.data.ai.AiVaultRepository
import app.rynpace.github.data.ai.ExternalMcpClient
import app.rynpace.github.data.ai.ExternalMcpServerConfig
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.ai.SubscriptionAiBridge
import app.rynpace.github.data.ai.UnifiedAiProviderClient
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.network.OpenFoodFactsResponse
import app.rynpace.github.data.network.OpenFoodFactsSearchResponse
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.workout.WeeklySplitScheduleCodec
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive regression tests verifying all Track 1 (P0/P1) and Track 2 AI & MCP enhancements.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiMcpEnhancementsV2Test {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var repo: CoreMetricRepository
    private lateinit var coordinator: AgentApprovalCoordinator

    private val stubOffApi = object : OpenFoodFactsApi {
        override suspend fun getProductByBarcode(barcode: String, fields: String) =
            OpenFoodFactsResponse(status = 0, code = barcode, product = null)

        override suspend fun searchProducts(
            query: String,
            searchSimple: Int,
            action: String,
            json: Int,
            pageSize: Int,
            fields: String
        ) = OpenFoodFactsSearchResponse(count = 0, products = emptyList())

        override suspend fun findHealthierAlternatives(
            categoryTag: String,
            grades: String,
            sortBy: String,
            pageSize: Int,
            fields: String
        ) = OpenFoodFactsSearchResponse(count = 0, products = emptyList())
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = UserPreferencesRepository(context)
        repo = CoreMetricRepository(db, stubOffApi, prefsRepo)
        coordinator = AgentApprovalCoordinator(repo, prefsRepo)
    }

    @After
    fun tearDown() {
        coordinator.shutdown()
        db.close()
    }

    @Test
    fun track1_geminiFiltersThinkingPartsAndOpenAiHandlesNullAndO1MiniSystemFold(): Unit = runBlocking {
        // 1) Gemini thinking parts with thought=true must never leak into visible text
        val geminiRoot = JSONObject(
            """{"candidates":[{"content":{"parts":[
                {"text":"hidden reasoning step","thought":true},
                {"text":"Final coaching advice."}
            ]}}]}"""
        )
        val extractedGemini = AiProviderRequestAdapter.extractGeminiVisibleText(geminiRoot)
        assertEquals("Final coaching advice.", extractedGemini)

        // 2) OpenAI null content must return empty string (NOT literal "null")
        val openAiNullRoot = JSONObject("""{"choices":[{"message":{"role":"assistant","content":null}}]}""")
        assertEquals("", AiProviderRequestAdapter.extractOpenAiMessageContent(openAiNullRoot))

        // 3) o1-mini folds system prompt into first user message instead of sending role=system
        val o1MiniProfile = AiProviderProfile(
            id = "o1m",
            name = "O1 Mini",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "o1-mini",
            apiKey = "sk-test"
        )
        val o1Payload = AiProviderRequestAdapter.buildOpenAiPayload(
            profile = o1MiniProfile,
            systemPrompt = "Be concise.",
            messages = listOf(AiRequestMessage(AiMessageRole.USER, "How many sets?")),
            temperature = 0.4,
            maxTokens = 500
        )
        val msgs = o1Payload.getJSONArray("messages")
        assertEquals(1, msgs.length())
        assertEquals("user", msgs.getJSONObject(0).getString("role"))
        assertTrue(msgs.getJSONObject(0).getString("content").contains("Be concise."))
        assertTrue(msgs.getJSONObject(0).getString("content").contains("How many sets?"))
        assertTrue(o1Payload.has("max_completion_tokens"))
        assertFalse(o1Payload.has("temperature"))

        // 4) JSON mode attaches response_format / responseMimeType / Ollama format + num_predict
        val gptProfile = o1MiniProfile.copy(modelId = "gpt-4.1-mini")
        val jsonOpenAi = AiProviderRequestAdapter.buildOpenAiPayload(
            profile = gptProfile,
            systemPrompt = "Return JSON",
            messages = listOf(AiRequestMessage(AiMessageRole.USER, "Meal")),
            temperature = 0.2,
            maxTokens = 800,
            jsonMode = true
        )
        assertEquals("json_object", jsonOpenAi.getJSONObject("response_format").getString("type"))

        val jsonGemini = AiProviderRequestAdapter.buildGeminiPayload(
            systemPrompt = "Return JSON",
            messages = listOf(AiRequestMessage(AiMessageRole.USER, "Meal")),
            temperature = 0.2,
            maxTokens = 800,
            jsonMode = true
        )
        assertEquals("application/json", jsonGemini.getJSONObject("generationConfig").getString("responseMimeType"))

        val ollamaProfile = AiProviderProfile(
            id = "ol",
            name = "Ollama",
            providerType = AiProviderType.OLLAMA,
            baseUrl = "http://127.0.0.1:11434",
            modelId = "llama3.2"
        )
        val jsonOllama = AiProviderRequestAdapter.buildOllamaPayload(
            profile = ollamaProfile,
            systemPrompt = "Return JSON",
            messages = listOf(AiRequestMessage(AiMessageRole.USER, "Meal")),
            temperature = 0.2,
            maxTokens = 750,
            jsonMode = true
        )
        assertEquals("json", jsonOllama.getString("format"))
        assertEquals(750, jsonOllama.getJSONObject("options").getInt("num_predict"))
    }

    @Test
    fun track1_testConnectionUses256TokensSkipsReviewAndAnthropicFetchesLiveModels(): Unit = runBlocking {
        var capturedMaxTokens = -1
        var capturedModelsHeaders = mapOf<String, String>()
        val fakeHttp = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            if (req.method == "GET" && req.url.encodedPath.endsWith("/models")) {
                capturedModelsHeaders = mapOf(
                    "x-api-key" to req.header("x-api-key").orEmpty(),
                    "anthropic-version" to req.header("anthropic-version").orEmpty()
                )
                return@addInterceptor Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"data":[{"id":"claude-sonnet-4-6"},{"id":"claude-haiku-4-5"}]}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            val buf = Buffer()
            req.body!!.writeTo(buf)
            val bodyJson = JSONObject(buf.readUtf8())
            capturedMaxTokens = bodyJson.optInt("max_tokens", -1)
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"content":[{"type":"text","text":"OK"}]}""".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()

        // Even with an active AiTransferReview that would block forever if prompted, testConnection() bypasses it cleanly.
        val review = AiTransferReview()
        val client = UnifiedAiProviderClient(httpClient = fakeHttp, transferReview = review)
        val claudeProfile = AiProviderProfile(
            id = "cl",
            name = "Claude",
            providerType = AiProviderType.ANTHROPIC,
            baseUrl = "https://api.anthropic.com/v1",
            modelId = "claude-sonnet-4-6",
            apiKey = "sk-ant-test"
        )
        val testRes = client.testConnection(claudeProfile)
        assertTrue(testRes.isSuccess)
        assertEquals(256, capturedMaxTokens)

        val liveModels = client.fetchAvailableModels(claudeProfile).getOrThrow()
        assertEquals(listOf("claude-sonnet-4-6", "claude-haiku-4-5"), liveModels)
        assertEquals("sk-ant-test", capturedModelsHeaders["x-api-key"])
        assertEquals("2023-06-01", capturedModelsHeaders["anthropic-version"])
    }

    @Test
    fun track1_weeklySplitNormalizesFullDayNamesDeduplicatesRoutinesAndHandlesNaN(): Unit = runBlocking {
        // Full weekday names ("Monday", "Thursday") + repeated routine name ("Full Body A")
        val splitPayload = JSONObject().put(
            "days",
            JSONArray()
                .put(
                    JSONObject()
                        .put("dayOfWeek", "Monday")
                        .put("routineName", "Full Body A")
                        .put("splitTag", "Full Body")
                        .put("isRestDay", false)
                        .put(
                            "exercises",
                            JSONArray().put(
                                JSONObject().put("name", "Barbell Squat").put("muscleGroup", "Quads").put("targetSets", 4)
                            )
                        )
                )
                .put(
                    JSONObject()
                        .put("dayOfWeek", "Thursday")
                        .put("routineName", "Full Body A")
                        .put("splitTag", "Full Body")
                        .put("isRestDay", false)
                        .put(
                            "exercises",
                            JSONArray().put(
                                JSONObject().put("name", "Barbell Squat").put("muscleGroup", "Quads").put("targetSets", 4)
                            )
                        )
                )
                .put(
                    JSONObject()
                        .put("dayOfWeek", "Sunday")
                        .put("routineName", "Rest")
                        .put("isRestDay", true)
                )
        )

        val parsed = AiActionProposalParser.sanitizeWritePayload(
            PendingWriteActionType.APPLY_WEEKLY_SPLIT,
            splitPayload,
            "AI"
        )
        assertNotNull(parsed)
        assertEquals("Mon", parsed!!.getJSONArray("days").getJSONObject(0).getString("dayOfWeek"))
        assertEquals("Thu", parsed.getJSONArray("days").getJSONObject(1).getString("dayOfWeek"))
        assertEquals("Sun", parsed.getJSONArray("days").getJSONObject(2).getString("dayOfWeek"))

        val queued = coordinator.enqueueWrite(
            source = "Test",
            actionType = PendingWriteActionType.APPLY_WEEKLY_SPLIT,
            title = "Full Body",
            summary = "2 days",
            payloadJson = splitPayload.toString()
        )
        val applyMsg = coordinator.approveWrite(queued.id).getOrThrow()
        assertTrue(applyMsg.contains("saved 1 routine"))
        val schedule = WeeklySplitScheduleCodec.decode(prefsRepo.preferencesFlow.first().weeklySplitScheduleJson)
        assertEquals("Full Body A", schedule["Mon"])
        assertEquals("Full Body A", schedule["Thu"])
        assertEquals("Rest", schedule["Sun"])
        assertEquals(1, repo.getAllRoutinesOnce().size)

        // NaN-safe food insert must not crash when model returns string "null" or non-numeric macros
        val nanFoodPayload = """{"name":"Mysterious Shake","servingGrams":"approx","calories":"N/A","proteinG":null,"carbsG":20,"fatG":5,"mealSlot":"SNACKS"}"""
        val queuedFood = coordinator.enqueueWrite(
            source = "Test",
            actionType = PendingWriteActionType.LOG_FOOD,
            title = "Shake",
            summary = "test",
            payloadJson = nanFoodPayload
        )
        assertTrue(coordinator.approveWrite(queuedFood.id).isSuccess)
        val logged = repo.getAllFoodLogsOnce().single()
        assertEquals(150.0, logged.servingGrams, 0.01)
        assertEquals(0.0, logged.calories, 0.01)
    }

    @Test
    fun track1_customGptOperationIdsAndRelaySecretPersistence(): Unit = runBlocking {
        val instructions = SubscriptionAiBridge.buildChatGptCustomGptInstructions("https://fit.example.org/api/v1")
        assertTrue(instructions.contains("getTodaySummary"))
        assertTrue(instructions.contains("getMuscleRecovery"))
        assertFalse(instructions.contains("getSummaryToday"))

        val cfg = LocalBridgeConfig(
            usernameHandle = "alex",
            baseDomain = "fit.example.org",
            relayGatewayUrl = "wss://relay.example.org/register",
            relayRegistrationSecret = "super-secret-relay-token"
        )
        assertFalse(cfg.toString().contains("super-secret-relay-token"))
        val vault = AiVaultRepository(context)
        vault.saveBridgeConfig(cfg)
        val restored = vault.getVaultOnce().bridgeConfig
        assertEquals("super-secret-relay-token", restored.relayRegistrationSecret)
    }

    @Test
    fun track1_mcpPromptsGetAndScopeEnforcement(): Unit = runBlocking {
        val bridge = LocalMcpRestBridgeServer(repository = repo, approvalCoordinator = coordinator)
        bridge.applyConfig(LocalBridgeConfig(enabled = false, port = 8787, bearerToken = "primary_admin_token_123456"))
        bridge.registerScopedToken(
            app.rynpace.github.data.ai.ScopedBridgeToken(
                clientId = "readonly-summary",
                label = "Summary Only",
                token = "scoped_readonly_token_123456",
                scopes = setOf("read:summary")
            )
        )
        val fullHeaders = mapOf(
            "Host" to "127.0.0.1:8787",
            "Authorization" to "Bearer primary_admin_token_123456",
            "Content-Type" to "application/json"
        )
        val readOnlyHeaders = mapOf(
            "Host" to "127.0.0.1:8787",
            "Authorization" to "Bearer scoped_readonly_token_123456",
            "Content-Type" to "application/json"
        )

        // 1) prompts/get returns structured coaching prompt messages
        val promptHttp = bridge.dispatchHttpRequest(
            app.rynpace.github.data.ai.BridgeIncomingRequest(
                method = "POST",
                path = "/mcp",
                headers = fullHeaders,
                body = JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", 42)
                    .put("method", "prompts/get")
                    .put("params", JSONObject().put("name", "daily_coaching_checkin"))
                    .toString()
            )
        )
        assertEquals(200, promptHttp.statusCode)
        val promptResult = JSONObject(promptHttp.body).getJSONObject("result")
        assertTrue(promptResult.getJSONArray("messages").length() >= 1)

        // 2) Read-only token must get HTTP 403 on REST POST /api/v1/logs/food
        val deniedRestFood = bridge.dispatchHttpRequest(
            app.rynpace.github.data.ai.BridgeIncomingRequest(
                method = "POST",
                path = "/api/v1/logs/food",
                headers = readOnlyHeaders,
                body = JSONObject().put("name", "Apple").put("calories", 95).toString()
            )
        )
        assertEquals(403, deniedRestFood.statusCode)

        // 3) Read-only token must be denied on MCP propose_log_weight
        val deniedWeight = bridge.dispatchHttpRequest(
            app.rynpace.github.data.ai.BridgeIncomingRequest(
                method = "POST",
                path = "/mcp",
                headers = readOnlyHeaders,
                body = JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", 43)
                    .put("method", "tools/call")
                    .put("params", JSONObject().put("name", "propose_log_weight").put("arguments", JSONObject().put("weightKg", 75.0)))
                    .toString()
            )
        )
        assertTrue(JSONObject(deniedWeight.body).has("error"))

        // 4) Read-only summary token must be denied on MCP resources/read for nutrition
        val deniedResource = bridge.dispatchHttpRequest(
            app.rynpace.github.data.ai.BridgeIncomingRequest(
                method = "POST",
                path = "/mcp",
                headers = readOnlyHeaders,
                body = JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", 44)
                    .put("method", "resources/read")
                    .put("params", JSONObject().put("uri", "rynpace://nutrition/today"))
                    .toString()
            )
        )
        assertTrue(JSONObject(deniedResource.body).has("error"))
        bridge.shutdown()
    }

    @Test
    fun track2_streamingSseAndWeeklyRollupAndTransferReviewQueue(): Unit = runBlocking {
        // 1) SSE streaming via OpenAI format delivers deltas incrementally
        val sseBody = listOf(
            """data: {"choices":[{"delta":{"content":"Great "}}]}""",
            """data: {"choices":[{"delta":{"content":"lift!"}}]}""",
            """data: [DONE]"""
        ).joinToString("\n")
        val streamingHttp = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "text/event-stream")
                .body(sseBody.toResponseBody("text/event-stream".toMediaType()))
                .build()
        }.build()
        val client = UnifiedAiProviderClient(httpClient = streamingHttp)
        val openAiProfile = AiProviderProfile(
            id = "oa",
            name = "OpenAI",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-4.1-mini",
            apiKey = "sk-test"
        )
        val chunks = mutableListOf<String>()
        val streamRes = client.completeStreaming(
            profile = openAiProfile,
            systemPrompt = "Coach",
            messages = listOf(AiRequestMessage(AiMessageRole.USER, "Hi"))
        ) { chunks += it }.getOrThrow()
        assertEquals(listOf("Great ", "lift!"), chunks)
        assertEquals("Great lift!", streamRes.text)

        // 2) Weekly rollup + exercise breakdown in buildLiveFitnessContext
        val today = CoreMetricDomain.todayDateKey()
        val yesterday = CoreMetricDomain.shiftDateKey(today, -1)
        repo.addFoodLog(FoodLogEntity(dateKey = today, mealSlot = "LUNCH", name = "Salmon Bowl", calories = 600.0, proteinG = 45.0, carbsG = 50.0, fatG = 20.0, servingGrams = 300.0))
        repo.addFoodLog(FoodLogEntity(dateKey = yesterday, mealSlot = "DINNER", name = "Steak Plate", calories = 800.0, proteinG = 65.0, carbsG = 40.0, fatG = 35.0, servingGrams = 350.0))
        repo.saveWorkout(
            title = "Upper Push",
            dateKey = today,
            durationMinutes = 45,
            notes = "",
            sets = listOf(
                WorkoutSetEntity(sessionId = 0L, exerciseName = "Barbell Bench Press", muscleGroup = "Chest", setOrder = 1, weightKg = 85.0, reps = 6, completed = true)
            )
        )
        val orchestrator = AiCoachOrchestrator(context, repo, client, ExternalMcpClient(), coordinator)
        val contextText = orchestrator.buildLiveFitnessContext(
            prefs = UserPreferences(),
            options = AiContextOptions(includeTodaySummary = true, includeRecentWorkouts = true),
            includeWeeklyRollup = true
        )
        assertTrue(contextText.contains("7-Day Nutrition Avg (2/7 days logged): 700 kcal/day"))
        assertTrue(contextText.contains("Barbell Bench Press 1s (85kg×6)"))

        // 3) AiTransferReview queues overlapping requests instead of immediately rejecting the second one
        val review = AiTransferReview()
        val t1 = app.rynpace.github.data.ai.AiTransfer("Dest1", null, "Sys", emptyList())
        val t2 = app.rynpace.github.data.ai.AiTransfer("Dest2", null, "Sys", emptyList())
        val d1 = async { review.confirm(t1) }
        val req1 = withTimeout(5_000L) { review.pending.filterNotNull().first() }
        val d2 = async { review.confirm(t2) }
        review.respond(req1, true)
        assertTrue(d1.await())
        val req2 = withTimeout(5_000L) { review.pending.filterNotNull().first() }
        assertEquals("Dest2", req2.data.destination)
        review.respond(req2, true)
        assertTrue(d2.await())

        // 4) ExternalMcpClient supports 2024-11-05 protocol version and trailing SSE without blank line
        val mcpHttp = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val buf = Buffer()
            req.body!!.writeTo(buf)
            val payload = JSONObject(buf.readUtf8())
            val method = payload.getString("method")
            val id = payload.optInt("id")
            val respObj = JSONObject().put("jsonrpc", "2.0").put("id", id)
            val code = when (method) {
                "initialize" -> {
                    respObj.put("result", JSONObject("""{"protocolVersion":"2024-11-05","capabilities":{"tools":{}}}"""))
                    200
                }
                "notifications/initialized" -> 202
                "tools/call" -> {
                    respObj.put("result", JSONObject("""{"content":[{"type":"text","text":"eof sse ok"}]}"""))
                    200
                }
                else -> 400
            }
            val bodyStr = if (code == 202) "" else "data: $respObj" // No trailing blank line!
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("OK")
                .header("Content-Type", if (code == 202) "application/json" else "text/event-stream")
                .body(bodyStr.toResponseBody())
                .build()
        }.build()
        val mcpClient = ExternalMcpClient(mcpHttp)
        val server = ExternalMcpServerConfig("s1", "Legacy2024", "http://127.0.0.1:9001/mcp")
        val toolOut = mcpClient.callTool(server, "ping", JSONObject()).getOrThrow()
        assertEquals("eof sse ok", toolOut)
    }
}
