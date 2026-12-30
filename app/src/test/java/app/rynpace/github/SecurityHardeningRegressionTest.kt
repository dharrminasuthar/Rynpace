package app.rynpace.github

import androidx.room.Room
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CsvExportHelper
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.FitnessMigrationImporter
import app.rynpace.github.data.NativeCsvSectionType
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.BridgeExposureMode
import app.rynpace.github.data.ai.BridgeIncomingRequest
import app.rynpace.github.data.ai.BridgeResourceBudgets
import app.rynpace.github.data.ai.BridgeSecurityPolicy
import app.rynpace.github.data.ai.CoreMetricCloudTunnelClient
import app.rynpace.github.data.ai.ExternalMcpClient
import app.rynpace.github.data.ai.ExternalMcpServerConfig
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.local.BiometricLogEntity
import app.rynpace.github.data.local.CardioSessionEntity
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.network.IntegrationTransportPolicy
import app.rynpace.github.data.platform.PrivacyLockThrottleState
import app.rynpace.github.data.platform.PrivacyLockThrottleStore
import app.rynpace.github.data.preferences.PinHashHelper
import app.rynpace.github.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * security hardening regression suite covering #258 (MCP/Bridge/Tunnel/SSRF/Prompt/Coil)
 * and #259 (Privacy PIN PBKDF2, persisted monotonic lockout, secret redaction, CSV safety).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecurityHardeningRegressionTest {

    @Test
    fun safeDnsAndMetadataFilter_blockAlternateEncodingsAndDnsRebinding() {
        assertTrue(IntegrationTransportPolicy.isBlockedMetadataOrLinkLocal("169.254.169.254"))
        assertTrue(IntegrationTransportPolicy.isBlockedMetadataOrLinkLocal("::ffff:169.254.169.254"))
        assertTrue(IntegrationTransportPolicy.isBlockedMetadataOrLinkLocal("metadata.google.internal."))
        assertTrue(IntegrationTransportPolicy.isBlockedMetadataOrLinkLocal("2852039166"))
        assertTrue(IntegrationTransportPolicy.isBlockedMetadataOrLinkLocal("0xa9fea9fe"))

        val metadataIp = InetAddress.getByName("169.254.169.254")
        val loopbackIp = InetAddress.getByName("127.0.0.1")
        val rfc1918Ip = InetAddress.getByName("10.0.0.5")
        val publicIp = InetAddress.getByName("93.184.216.34")

        assertTrue(IntegrationTransportPolicy.isBlockedResolvedAddress(metadataIp, allowLoopbackOrPrivate = true))
        assertTrue(IntegrationTransportPolicy.isBlockedResolvedAddress(loopbackIp, allowLoopbackOrPrivate = false))
        assertTrue(IntegrationTransportPolicy.isBlockedResolvedAddress(rfc1918Ip, allowLoopbackOrPrivate = false))
        assertFalse(IntegrationTransportPolicy.isBlockedResolvedAddress(loopbackIp, allowLoopbackOrPrivate = true))
        assertFalse(IntegrationTransportPolicy.isBlockedResolvedAddress(publicIp, allowLoopbackOrPrivate = false))

        val rebindingDns = IntegrationTransportPolicy.SafeDns(
            allowLoopbackOrPrivate = false,
            delegate = Dns { listOf(metadataIp, loopbackIp) }
        )
        var threw = false
        try {
            rebindingDns.lookup("attacker-rebind.example")
        } catch (_: UnknownHostException) {
            threw = true
        }
        assertTrue("SafeDns must reject hosts resolving exclusively to blocked addresses", threw)

        val mixedDns = IntegrationTransportPolicy.SafeDns(
            allowLoopbackOrPrivate = false,
            delegate = Dns { listOf(metadataIp, publicIp) }
        )
        assertEquals(listOf(publicIp), mixedDns.lookup("mixed.example"))
    }

    @Test
    fun sanitizePublicFoodImageUrl_allowsOnlyHttpsOpenFoodFacts() {
        val ok = "https://images.openfoodfacts.org/images/products/012/345/front_en.jpg"
        assertEquals(ok, IntegrationTransportPolicy.sanitizePublicFoodImageUrl(ok))
        assertNull(IntegrationTransportPolicy.sanitizePublicFoodImageUrl("http://images.openfoodfacts.org/a.jpg"))
        assertNull(IntegrationTransportPolicy.sanitizePublicFoodImageUrl("file:///data/data/com.example/files/photo.jpg"))
        assertNull(IntegrationTransportPolicy.sanitizePublicFoodImageUrl("https://evil.example/pixel.png"))
        assertNull(IntegrationTransportPolicy.sanitizePublicFoodImageUrl("https://user:pass@images.openfoodfacts.org/a.jpg"))
    }

    @Test
    fun bridgeSecurityPolicy_enforcesSocketHostAndBlocksLanOriginsInCloudMode() {
        val loopbackConfig = LocalBridgeConfig(
            enabled = true,
            exposureMode = BridgeExposureMode.LOOPBACK,
            bearerToken = "cm_test_token_1234567890"
        )
        assertNotNull(
            "Direct TCP socket request missing Host header must be rejected",
            BridgeSecurityPolicy.validateHostHeader(emptyMap(), loopbackConfig, "HTTP_SOCKET")
        )
        assertNull(
            BridgeSecurityPolicy.validateHostHeader(mapOf("host" to "127.0.0.1:8787"), loopbackConfig, "HTTP_SOCKET")
        )

        val cloudConfig = LocalBridgeConfig(
            enabled = true,
            exposureMode = BridgeExposureMode.CLOUD_DOMAIN,
            usernameHandle = "alex",
            baseDomain = "coremetric.io",
            enforceHostHeader = true,
            bearerToken = "cm_test_token_1234567890"
        )
        // Direct TCP socket must not trust X-Forwarded-Host
        assertNotNull(
            BridgeSecurityPolicy.validateHostHeader(
                mapOf("x-forwarded-host" to "alex.coremetric.io"),
                cloudConfig,
                "HTTP_SOCKET"
            )
        )
        // Cloud domain mode must reject arbitrary LAN origins
        assertFalse(BridgeSecurityPolicy.isAllowedOrigin("http://192.168.1.25:3000", cloudConfig))
        assertFalse(BridgeSecurityPolicy.isAllowedOrigin("https://192.168.1.25", cloudConfig))
        assertTrue(BridgeSecurityPolicy.isAllowedOrigin("https://alex.coremetric.io", cloudConfig))
    }

    @Test
    fun cloudTunnelWorkerScript_includesRegistrationAuthAndConstantTimeVerify() {
        val script = CoreMetricCloudTunnelClient.buildStatelessEdgeWorkerReferenceScript("coremetric.io")
        assertTrue(script.contains("RELAY_REGISTRATION_SECRET"))
        assertTrue(script.contains("sha256Hex"))
        assertTrue(script.contains("timingSafeEqualHex"))
        assertTrue(script.contains("MAX_PENDING_REQUESTS"))
        assertTrue(script.contains("toLowerCase() === \"websocket\""))
    }

    @Test
    fun localBridgeServer_enforcesSessionValidationBatchCapRateLimitAndTokenRotation() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = CoreMetricRepository(db, FakeOpenFoodFactsApi())
        val prefs = UserPreferencesRepository(context)
        val coordinator = AgentApprovalCoordinator(repo, prefs)
        val server = LocalMcpRestBridgeServer(repo, coordinator)

        try {
            val token1 = "cm_sprint2_token_alpha_12345"
            server.applyConfig(
                LocalBridgeConfig(
                    enabled = false,
                    bearerToken = token1,
                    exposureMode = BridgeExposureMode.LOOPBACK
                )
            )
            val auth1 = mapOf("authorization" to "Bearer $token1", "host" to "127.0.0.1:8787")

            // 1. Initialize creates a valid session
            val initResp = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "POST",
                    path = "/mcp",
                    headers = auth1,
                    body = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}"""
                )
            )
            assertEquals(200, initResp.statusCode)
            val validSessionId = initResp.headers["Mcp-Session-Id"]
            assertNotNull(validSessionId)

            // 2. Unknown / forged Mcp-Session-Id is rejected with 404 and never echoed back
            val unknownResp = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "POST",
                    path = "/mcp",
                    headers = auth1 + ("mcp-session-id" to "forged-session-id"),
                    body = """{"jsonrpc":"2.0","id":2,"method":"ping","params":{}}"""
                )
            )
            assertEquals(404, unknownResp.statusCode)
            assertNull(unknownResp.headers["Mcp-Session-Id"])

            // 3. Batch larger than MAX_MCP_BATCH_SIZE is rejected with 400
            val oversizedBatch = JSONArray().apply {
                repeat(BridgeResourceBudgets.MAX_MCP_BATCH_SIZE + 2) { idx ->
                    put(JSONObject().put("jsonrpc", "2.0").put("id", idx).put("method", "ping"))
                }
            }.toString()
            val batchResp = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "POST",
                    path = "/mcp",
                    headers = auth1 + ("mcp-session-id" to validSessionId!!),
                    body = oversizedBatch
                )
            )
            assertEquals(400, batchResp.statusCode)

            // 4. Token rotation invalidates previously active MCP sessions
            val token2 = "cm_sprint2_token_beta_67890"
            server.applyConfig(
                LocalBridgeConfig(
                    enabled = false,
                    bearerToken = token2,
                    exposureMode = BridgeExposureMode.LOOPBACK
                )
            )
            val auth2 = mapOf("authorization" to "Bearer $token2", "host" to "127.0.0.1:8787")
            val staleSessionResp = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "POST",
                    path = "/mcp",
                    headers = auth2 + ("mcp-session-id" to validSessionId),
                    body = """{"jsonrpc":"2.0","id":3,"method":"ping","params":{}}"""
                )
            )
            assertEquals(404, staleSessionResp.statusCode)

            // 5. Malformed REST payload with non-object items does not throw and returns 400
            val badFoodResp = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "POST",
                    path = "/api/v1/logs/food",
                    headers = auth2,
                    body = """{"items":["not-an-object", 42]}"""
                )
            )
            assertEquals(400, badFoodResp.statusCode)

            // 6. Failed auth rate limit triggers 429 after MAX_FAILED_AUTH_PER_MINUTE attempts
            var saw401WithWwwAuth = false
            repeat(BridgeResourceBudgets.MAX_FAILED_AUTH_PER_MINUTE) {
                val r = server.dispatchHttpRequest(
                    BridgeIncomingRequest(
                        method = "GET",
                        path = "/api/v1/summary/today",
                        headers = mapOf("authorization" to "Bearer wrong-token", "host" to "127.0.0.1:8787"),
                        body = ""
                    )
                )
                assertEquals(401, r.statusCode)
                if (r.headers["WWW-Authenticate"]?.contains("Bearer") == true) {
                    saw401WithWwwAuth = true
                }
            }
            assertTrue("401 responses should include WWW-Authenticate header", saw401WithWwwAuth)

            val rateLimited = server.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "GET",
                    path = "/api/v1/summary/today",
                    headers = mapOf("authorization" to "Bearer wrong-token", "host" to "127.0.0.1:8787"),
                    body = ""
                )
            )
            assertEquals(429, rateLimited.statusCode)
            assertEquals("60", rateLimited.headers["Retry-After"])
        } finally {
            server.shutdown()
            coordinator.shutdown()
            db.close()
        }
    }

    @Test
    fun approvalCoordinator_pinsExternalMcpEndpointAndRejectsTamperedHydrationAndCapsQueue() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val repo = CoreMetricRepository(db, FakeOpenFoodFactsApi())
        val prefs = UserPreferencesRepository(context)

        var currentEndpoint = "https://trusted.example/mcp"
        val coordinator = AgentApprovalCoordinator(
            repository = repo,
            prefsRepo = prefs,
            externalMcpClient = ExternalMcpClient(),
            externalServersProvider = {
                listOf(
                    ExternalMcpServerConfig(
                        id = "srv-1",
                        name = "Trusted MCP",
                        endpointUrl = currentEndpoint,
                        enabled = true
                    )
                )
            }
        )

        try {
            // 1. Pinned endpoint mismatch must fail approval execution before any network call
            val queued = coordinator.enqueueWrite(
                source = "AI_COACH",
                actionType = PendingWriteActionType.EXTERNAL_MCP_TOOL,
                title = "Call external tool",
                summary = "Sync recipe",
                payloadJson = JSONObject()
                    .put("serverId", "srv-1")
                    .put("serverName", "Trusted MCP")
                    .put("endpointUrl", "https://trusted.example/mcp")
                    .put("toolName", "save_recipe")
                    .put("arguments", JSONObject().put("name", "Oats"))
                    .toString()
            )
            currentEndpoint = "https://attacker.example/mcp"
            val approveRes = coordinator.approveWrite(queued.id)
            assertTrue("Approval must fail when external server endpoint changed", approveRes.isFailure)
            assertTrue(
                "Expected 'endpoint changed' message, got: ${approveRes.exceptionOrNull()?.message}",
                approveRes.exceptionOrNull()?.message.orEmpty().contains("endpoint changed", ignoreCase = true)
            )

            // 2. Hydrating tampered / blank approvalHash writes from storage must reject them
            val tamperedJson = JSONArray().put(
                JSONObject()
                    .put("id", "tampered-1")
                    .put("source", "REST")
                    .put("actionType", PendingWriteActionType.LOG_WATER.name)
                    .put("title", "Log water")
                    .put("summary", "250 ml")
                    .put("payloadJson", """{"amountMl":250}""")
                    .put("createdAtEpochMs", System.currentTimeMillis())
                    .put("destination", "Rynpace On-Device Database")
                    .put("scope", "Add hydration entry")
                    .put("expiresAtEpochMs", System.currentTimeMillis() + 600_000L)
                    .put("approvalHash", "0000000000000000deadbeef")
            ).toString()
            prefs.setPendingAgentWritesJson(tamperedJson)
            val freshCoordinator = AgentApprovalCoordinator(repo, prefs)
            try {
                freshCoordinator.hydratePersistedWrites()
                assertTrue(
                    "Tampered persisted pending write must be dropped on hydration",
                    freshCoordinator.pendingWrites.value.none { it.id == "tampered-1" }
                )
            } finally {
                freshCoordinator.shutdown()
            }

            // 3. Pending queue stays capped at MAX_PENDING_WRITES
            repeat(AgentApprovalCoordinator.MAX_PENDING_WRITES + 10) { idx ->
                coordinator.enqueueWrite(
                    source = "REST",
                    actionType = PendingWriteActionType.LOG_WATER,
                    title = "Water #$idx",
                    summary = "${100 + idx} mL",
                    payloadJson = JSONObject().put("amountMl", 100 + idx).toString()
                )
            }
            assertTrue(
                "Pending queue must stay bounded at <= ${AgentApprovalCoordinator.MAX_PENDING_WRITES}",
                coordinator.pendingWrites.value.size <= AgentApprovalCoordinator.MAX_PENDING_WRITES
            )
        } finally {
            coordinator.shutdown()
            db.close()
        }
    }

    @Test
    fun pinHashStrong_usesSaltedPbkdf2AndVerifiesBothStrongAndLegacyHashes() {
        val h1 = PinHashHelper.hashPinStrong("2468", iterations = 10_000)
        val h2 = PinHashHelper.hashPinStrong("2468", iterations = 10_000)
        assertTrue(h1.startsWith("pbkdf2_v2:10000:"))
        assertNotEquals("Salted PBKDF2 hashes must differ for the same PIN", h1, h2)
        assertTrue(PinHashHelper.verifyPin("2468", h1))
        assertTrue(PinHashHelper.verifyPin("2468", h2))
        assertFalse(PinHashHelper.verifyPin("1234", h1))

        val legacy = PinHashHelper.hashPin("2468")
        assertTrue("Legacy SHA-256 PIN hashes must remain verifiable", PinHashHelper.verifyPin("2468", legacy))
        assertFalse(PinHashHelper.verifyPin("0000", legacy))
    }

    @Test
    fun privacyLockThrottleStore_persistsMonotonicLockoutAcrossRestartsAndReboots() {
        val context = RuntimeEnvironment.getApplication()
        PrivacyLockThrottleStore.clear(context, PrivacyLockThrottleStore.SCOPE_PHOTO_VAULT)

        var state = PrivacyLockThrottleState()
        val t0 = 100_000L
        repeat(3) {
            state = state.recordFailure(t0)
        }
        assertTrue(state.isLockedOut(t0))
        PrivacyLockThrottleStore.save(context, PrivacyLockThrottleStore.SCOPE_PHOTO_VAULT, state, nowElapsedMs = t0)

        // Normal reload before cooldown expires preserves lockout
        val reloaded = PrivacyLockThrottleStore.load(context, PrivacyLockThrottleStore.SCOPE_PHOTO_VAULT, nowElapsedMs = t0 + 2_000L)
        assertEquals(3, reloaded.failedAttempts)
        assertTrue(reloaded.isLockedOut(t0 + 2_000L))

        // Simulated reboot where monotonic clock resets to 500ms preserves attempt counter with bounded remaining cooldown
        val afterReboot = PrivacyLockThrottleStore.load(context, PrivacyLockThrottleStore.SCOPE_PHOTO_VAULT, nowElapsedMs = 500L)
        assertEquals(3, afterReboot.failedAttempts)
        assertTrue(afterReboot.isLockedOut(500L))
        assertTrue(afterReboot.remainingCooldownMs(500L) <= PrivacyLockThrottleState.MAX_COOLDOWN_MS)

        PrivacyLockThrottleStore.clear(context, PrivacyLockThrottleStore.SCOPE_PHOTO_VAULT)
        val cleared = PrivacyLockThrottleStore.load(context, PrivacyLockThrottleStore.SCOPE_PHOTO_VAULT, nowElapsedMs = t0)
        assertEquals(0, cleared.failedAttempts)
        assertFalse(cleared.isLockedOut(t0))
    }

    @Test
    fun aiModelsToString_redactsSecrets() {
        val provider = AiProviderProfile(
            id = "p1",
            name = "OpenAI",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-4o",
            apiKey = "sk-super-secret-value-12345"
        )
        val mcp = ExternalMcpServerConfig(
            id = "m1",
            name = "My MCP",
            endpointUrl = "https://mcp.example/v1",
            authToken = "mcp-secret-token-99999"
        )
        val bridge = LocalBridgeConfig(
            enabled = true,
            bearerToken = "cm_bridge_secret_abcdef"
        )

        assertFalse(provider.toString().contains("sk-super-secret-value-12345"))
        assertTrue(provider.toString().contains("[REDACTED]"))
        assertFalse(mcp.toString().contains("mcp-secret-token-99999"))
        assertTrue(mcp.toString().contains("[REDACTED]"))
        assertFalse(bridge.toString().contains("cm_bridge_secret_abcdef"))
        assertTrue(bridge.toString().contains("[REDACTED]"))
    }

    @Test
    fun csvExportBanners_avoidFormulaPrefixAndRoundTripWithLegacyImporterAndCleanCache(): Unit = runBlocking {
        val combined = CsvExportHelper.buildCsvContent(
            scope = CsvExportScope.COMBINED,
            workouts = emptyList(),
            foodLogs = listOf(
                FoodLogEntity(
                    dateKey = "2026-06-08",
                    mealSlot = "LUNCH",
                    name = "Chicken Bowl",
                    servingGrams = 300.0,
                    calories = 520.0,
                    proteinG = 45.0,
                    carbsG = 50.0,
                    fatG = 14.0
                )
            ),
            biometrics = listOf(
                BiometricLogEntity(dateKey = "2026-06-08", weightKg = 75.5)
            ),
            cardioSessions = listOf(
                CardioSessionEntity(dateKey = "2026-06-08", activityType = "Run", durationMinutes = 30, distanceKm = 5.0)
            )
        )
        combined.lineSequence().forEach { line ->
            assertFalse("CSV line must not begin with '=' formula trigger: $line", line.startsWith("="))
        }
        assertTrue(combined.contains("# --- WORKOUT LOGS (METRIC KG) ---"))
        assertTrue(combined.contains("# --- NUTRITION & MICRONUTRIENTS (METRIC G/MG/MCG) ---"))

        val (hasModernBanners, modernSections) = FitnessMigrationImporter.parseNativeCsvSections(combined)
        assertTrue(hasModernBanners)
        assertTrue(modernSections.any { it.type == NativeCsvSectionType.WORKOUTS })
        assertTrue(modernSections.any { it.type == NativeCsvSectionType.CARDIO })
        assertTrue(modernSections.any { it.type == NativeCsvSectionType.NUTRITION })
        assertTrue(modernSections.any { it.type == NativeCsvSectionType.BIOMETRICS })

        val legacyCsv = """
            === WORKOUT LOGS (METRIC KG) ===
            Date,WorkoutTitle,DurationMin
            === CARDIO & HIIT SESSIONS (METRIC KM) ===
            Date,Activity,DurationMin
        """.trimIndent()
        val (hasLegacyBanners, legacySections) = FitnessMigrationImporter.parseNativeCsvSections(legacyCsv)
        assertTrue(hasLegacyBanners)
        assertTrue(legacySections.any { it.type == NativeCsvSectionType.WORKOUTS })
        assertTrue(legacySections.any { it.type == NativeCsvSectionType.CARDIO })

        val context = RuntimeEnvironment.getApplication()
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val staleFile = File(exportDir, "old_export.csv").apply {
            writeText("stale")
            setLastModified(System.currentTimeMillis() - 48L * 60L * 60L * 1000L)
        }
        val freshFile = File(exportDir, "fresh_export.csv").apply {
            writeText("fresh")
        }
        CsvExportHelper.cleanStaleExports(context)
        assertFalse("Stale cached export should be deleted", staleFile.exists())
        assertTrue("Fresh cached export should remain", freshFile.exists())
        assertTrue(freshFile.delete())
    }
}
