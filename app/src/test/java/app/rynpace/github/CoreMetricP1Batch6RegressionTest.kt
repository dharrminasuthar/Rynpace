package app.rynpace.github

import app.rynpace.github.data.ai.launchTrackedBridgeRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AiCoachOrchestrator
import app.rynpace.github.data.ai.AiContextOptions
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.AiUrlValidator
import app.rynpace.github.data.ai.AiVaultRepository
import app.rynpace.github.data.ai.AndroidKeystoreSecretCipher
import app.rynpace.github.data.ai.ApprovalStatus
import app.rynpace.github.data.ai.BridgeExposureMode
import app.rynpace.github.data.ai.BridgeHttpResponse
import app.rynpace.github.data.ai.BridgeIncomingRequest
import app.rynpace.github.data.ai.BridgeResourceBudgets
import app.rynpace.github.data.ai.BridgeSecurityPolicy
import app.rynpace.github.data.ai.CoreMetricCloudTunnelClient
import app.rynpace.github.data.ai.ExternalMcpClient
import app.rynpace.github.data.ai.ExternalMcpServerConfig
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.McpToolDefinition
import app.rynpace.github.data.ai.MealPhotoPreparer
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.ai.SecretStorageCipher
import app.rynpace.github.data.ai.UnifiedAiProviderClient
import app.rynpace.github.data.ai.VaultStorageErrorReason
import app.rynpace.github.data.ai.VaultStorageException
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.network.IntegrationTransportPolicy
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.platform.PrivacyLockThrottleState
import app.rynpace.github.data.platform.PrivacyScreenProtectionPolicy
import app.rynpace.github.data.preferences.CustomTimedReminder
import app.rynpace.github.data.preferences.PinHashHelper
import app.rynpace.github.data.preferences.ReminderCategory
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.workout.ExerciseGuideCatalog
import app.rynpace.github.ui.workout.ExerciseMotionPattern
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Comprehensive regression test suite covering:
 * - Verification edge cases for #119 (Bench Hamstring Curl vs Chest Press) & #137 (Editing reminder note preserves linkedHabitId)
 * - Batch 6 P1 Security, Reliability & Media issues: #160, #166, #167, #168, #169, #170, #171
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreMetricP1Batch6RegressionTest {

    private lateinit var context: Context
    private lateinit var database: CoreMetricDatabase
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var repo: CoreMetricRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = UserPreferencesRepository(context)
        repo = CoreMetricRepository(
            database = database,
            openFoodFactsApi = OpenFoodFactsApi.create(),
            prefsRepo = prefsRepo
        )
    }

    @After
    fun tearDown() {
        runBlocking {
            runCatching { prefsRepo.setPrivacyLock(enabled = false, pinPlaintext = null) }
        }
        database.close()
    }

    // ============================================================================================
    // #119 Edge Case: Lower-body exercises mentioning "bench" must never show chest press guides
    // ============================================================================================

    @Test
    fun issue119_hamstringCurlOnBench_doesNotResolveToChestPressGuide() {
        val benchLowerBodyCases = listOf(
            "Hamstring Curl on a Bench" to "Hamstrings",
            "Hamstring Curl on a Bench" to "Legs",
            "Bench Hamstring Curl" to "Legs",
            "Lying Bench Leg Curl" to "Hamstrings",
            "Single-Leg Bench Glute Bridge" to "Glutes",
            "Bench Hip Thrust" to "Glutes"
        )
        benchLowerBodyCases.forEach { (exerciseName, group) ->
            val guide = ExerciseGuideCatalog.resolve(exerciseName, group)
            assertNotEquals(
                "Expected '$exerciseName' ($group) NOT to resolve to BENCH_PRESS, got: ${guide.name}",
                ExerciseMotionPattern.BENCH_PRESS,
                guide.motionPattern
            )
            assertNotEquals(
                "Expected '$exerciseName' ($group) NOT to resolve to INCLINE_PRESS, got: ${guide.name}",
                ExerciseMotionPattern.INCLINE_PRESS,
                guide.motionPattern
            )
            assertFalse(
                "Expected '$exerciseName' ($group) NOT to show chest press instructions",
                guide.formSteps.any { it.contains("mid-chest", ignoreCase = true) || it.contains("chest press", ignoreCase = true) }
            )
        }

        // Legitimate chest bench presses must still resolve accurately
        val flatBench = ExerciseGuideCatalog.resolve("Flat Bench Press", "Chest")
        assertTrue(flatBench.hasVerifiedVisualGuide)
        assertEquals(ExerciseMotionPattern.BENCH_PRESS, flatBench.motionPattern)

        val inclineBench = ExerciseGuideCatalog.resolve("Incline Dumbbell Bench", "Chest")
        assertTrue(inclineBench.hasVerifiedVisualGuide)
        assertEquals(ExerciseMotionPattern.INCLINE_PRESS, inclineBench.motionPattern)
    }

    // ============================================================================================
    // #137 Edge Case: Editing a habit reminder's note preserves its linkedHabitId
    // ============================================================================================

    @Test
    fun issue137_editingHabitReminderNote_preservesLinkedHabitId() : Unit = runBlocking {
        val original = CustomTimedReminder(
            id = "rem_vit_d3",
            slotId = 7,
            title = "Vitamin D3",
            note = "Take with breakfast",
            category = ReminderCategory.SUPPLEMENT,
            hour = 8,
            minute = 30,
            enabled = true,
            linkedHabitId = 42L
        )
        prefsRepo.upsertCustomReminder(original)

        // Simulate editing only the note (even if a caller omits linkedHabitId on same-title SUPPLEMENT edit)
        prefsRepo.upsertCustomReminder(
            original.copy(
                note = "Take with eggs and avocado",
                linkedHabitId = null
            )
        )

        val stored = prefsRepo.preferencesFlow.first().customReminders.first { it.id == "rem_vit_d3" }
        assertEquals(42L, stored.linkedHabitId)
        assertEquals(7, stored.slotId)
        assertEquals("Take with eggs and avocado", stored.note)

        // Changing category away from SUPPLEMENT should clear linkedHabitId
        prefsRepo.upsertCustomReminder(
            stored.copy(
                category = ReminderCategory.FOOD,
                linkedHabitId = null
            )
        )
        val recategorized = prefsRepo.preferencesFlow.first().customReminders.first { it.id == "rem_vit_d3" }
        assertNull(recategorized.linkedHabitId)
    }

    // ============================================================================================
    // #160: Bounded meal photo decoding & EXIF orientation handling before AI analysis
    // ============================================================================================

    @Test
    fun issue160_computeInSampleSize_boundsLargeImageMemoryAndOutputDimension() {
        val sample = MealPhotoPreparer.computeInSampleSize(
            sourceWidth = 8000,
            sourceHeight = 6000,
            maxDimensionPx = MealPhotoPreparer.MAX_OUTPUT_DIMENSION_PX,
            maxDecodedPixels = MealPhotoPreparer.MAX_DECODED_PIXELS
        )
        assertTrue("Expected subsampling > 1 for 48MP image, got $sample", sample >= 4)
        val decodedPixels = (8000L / sample) * (6000L / sample)
        assertTrue(
            "Decoded pixel count ($decodedPixels) must stay within ceiling",
            decodedPixels <= MealPhotoPreparer.MAX_DECODED_PIXELS
        )
    }

    @Test
    fun issue160_readsEmbeddedOrientationFromTheActualJpegStream(): Unit = runBlocking {
        val file = java.io.File.createTempFile("orientation", ".jpg", context.cacheDir)
        try {
            file.writeBytes(createSyntheticJpegBytes(width = 320, height = 160))
            ExifInterface(file).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                saveAttributes()
            }
            val result = MealPhotoPreparer.prepareFromStreamOpener(
                openStream = { file.inputStream() }
            ).getOrThrow()
            assertEquals(160, result.width)
            assertEquals(320, result.height)
        } finally {
            file.delete()
        }
    }

    @Test
    fun issue160_prepareFromStreamOpener_appliesExifRotationAndMirrorAndBoundsOutput() : Unit = runBlocking {
        // Create synthetic asymmetric landscape photo (1600x800) so 90/270 deg rotations swap dimensions
        val jpegBytes = createSyntheticJpegBytes(width = 1600, height = 800)

        val upright = MealPhotoPreparer.prepareFromStreamOpener(
            openStream = { ByteArrayInputStream(jpegBytes) },
            exifOrientationOverride = ExifInterface.ORIENTATION_NORMAL
        ).getOrThrow()
        assertTrue("Output width must be <= 1024", upright.width <= 1024)
        assertTrue("Output height must be <= 1024", upright.height <= 1024)
        assertEquals(1024, upright.width)
        assertEquals(512, upright.height)
        assertTrue(Base64.decode(upright.base64Jpeg, Base64.NO_WRAP).isNotEmpty())

        val rotated90 = MealPhotoPreparer.prepareFromStreamOpener(
            openStream = { ByteArrayInputStream(jpegBytes) },
            exifOrientationOverride = ExifInterface.ORIENTATION_ROTATE_90
        ).getOrThrow()
        assertEquals("90-degree EXIF rotation must swap width & height", 512, rotated90.width)
        assertEquals("90-degree EXIF rotation must swap width & height", 1024, rotated90.height)

        val rotated270 = MealPhotoPreparer.prepareFromStreamOpener(
            openStream = { ByteArrayInputStream(jpegBytes) },
            exifOrientationOverride = ExifInterface.ORIENTATION_ROTATE_270
        ).getOrThrow()
        assertEquals(512, rotated270.width)
        assertEquals(1024, rotated270.height)

        val transposed = MealPhotoPreparer.prepareFromStreamOpener(
            openStream = { ByteArrayInputStream(jpegBytes) },
            exifOrientationOverride = ExifInterface.ORIENTATION_TRANSPOSE
        ).getOrThrow()
        assertEquals("Transposed EXIF must swap width & height", 512, transposed.width)
        assertEquals("Transposed EXIF must swap width & height", 1024, transposed.height)

        val flipped = MealPhotoPreparer.prepareFromStreamOpener(
            openStream = { ByteArrayInputStream(jpegBytes) },
            exifOrientationOverride = ExifInterface.ORIENTATION_FLIP_HORIZONTAL
        ).getOrThrow()
        assertEquals(1024, flipped.width)
        assertEquals(512, flipped.height)
    }

    @Test
    fun issue160_corruptOversizedOrUnreadablePhoto_failsCleanlyWithoutCallingAiProvider() : Unit = runBlocking {
        // 1. Corrupt bytes fail cleanly
        val corruptResult = MealPhotoPreparer.prepareFromStreamOpener(
            openStream = { ByteArrayInputStream("not-a-valid-image".toByteArray()) }
        )
        assertTrue(corruptResult.isFailure)
        assertTrue(corruptResult.exceptionOrNull()?.message.orEmpty().contains("Unsupported", ignoreCase = true))

        // 2. Oversized stream beyond byte cap fails cleanly
        val jpegBytes = createSyntheticJpegBytes(width = 600, height = 400)
        val oversizedResult = MealPhotoPreparer.prepareFromStreamOpener(
            openStream = { ByteArrayInputStream(jpegBytes) },
            maxSourceBytes = 64L
        )
        assertTrue(oversizedResult.isFailure)
        assertTrue(
            "Expected size limit message, got: ${oversizedResult.exceptionOrNull()?.message}",
            oversizedResult.exceptionOrNull()?.message.orEmpty().contains("limit", ignoreCase = true)
        )

        // 3. Orchestrator aborts before calling UnifiedAiProviderClient when photo URI cannot be opened
        val providerCalls = AtomicInteger(0)
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                providerCalls.incrementAndGet()
                fakeJsonResponse(chain.request(), 200, """{"choices":[{"message":{"content":"{}"}}]}""")
            }
            .build()
        val providerClient = UnifiedAiProviderClient(fakeClient)
        val coordinator = AgentApprovalCoordinator(repo, prefsRepo)
        val orchestrator = AiCoachOrchestrator(
            context = context,
            repository = repo,
            providerClient = providerClient,
            externalMcpClient = ExternalMcpClient(fakeClient),
            approvalCoordinator = coordinator
        )
        val visionProfile = AiProviderProfile(
            id = "p_vision",
            name = "Vision Test",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-4o",
            apiKey = "sk-test-secret",
            supportsVision = true
        )
        val estimateRes = orchestrator.estimateMealFromPhoto(
            profile = visionProfile,
            imageUri = Uri.parse("content://com.example.missing/photo.jpg"),
            defaultSlot = MealSlot.LUNCH
        )
        assertTrue(estimateRes.isFailure)
        assertEquals("Provider must NOT be called when photo preparation fails", 0, providerCalls.get())
        coordinator.shutdown()
    }

    // ============================================================================================
    // #166: Protected storage required for saved AI provider settings in production
    // ============================================================================================

    @Test
    fun issue166_defaultCipherSelection_alwaysRequiresKeystoreInProductionAndRealDevices() {
        val releaseCipher = AiVaultRepository.selectDefaultCipher(
            requireProtectedStorage = true,
            isDebugBuild = false,
            isRobolectric = true
        )
        assertTrue("Release builds MUST use AndroidKeystoreSecretCipher", releaseCipher is AndroidKeystoreSecretCipher)
        assertTrue(releaseCipher.isProtected)

        val realDeviceDebugCipher = AiVaultRepository.selectDefaultCipher(
            requireProtectedStorage = false,
            isDebugBuild = true,
            isRobolectric = false
        )
        assertTrue("Real Android devices MUST use AndroidKeystoreSecretCipher", realDeviceDebugCipher is AndroidKeystoreSecretCipher)
        assertTrue(realDeviceDebugCipher.isProtected)

        // AndroidKeystoreSecretCipher explicitly rejects legacy insecure base64 fallback data
        val legacyDecrypt = AndroidKeystoreSecretCipher().decrypt("b64_test:c2VjcmV0")
        assertTrue(legacyDecrypt.isFailure)
        assertEquals(
            VaultStorageErrorReason.CORRUPTED_DATA,
            (legacyDecrypt.exceptionOrNull() as? VaultStorageException)?.reason
        )
    }

    @Test
    fun issue49_disconnectionSurvivesReloadAndPreservesOtherServices(): Unit = runBlocking {
        val cipher = ControllableTestSecretCipher()
        fun reload() = AiVaultRepository(context, secretCipher = cipher, requireProtectedStorage = true)
        val vault = reload()
        vault.resetProtectedVaultSecrets()
        prefsRepo.setDailyStepGoal(10300)
        val a = AiProviderProfile("a", "A", AiProviderType.OPENAI, "https://api.openai.com/v1", "gpt-4o")
        vault.saveProviderProfile(a)
        vault.saveProviderProfile(a.copy(id = "b", name = "B"))
        vault.saveExternalMcpServer(ExternalMcpServerConfig("tool", "Tracker", "https://example.test"))
        vault.saveBridgeConfig(LocalBridgeConfig(enabled = true))
        val oldToken = vault.getVaultOnce().bridgeConfig.bearerToken
        vault.deleteProviderProfile("a")
        assertEquals(listOf("b"), reload().getVaultOnce().profiles.map { it.id })
        assertEquals(1, reload().getVaultOnce().externalMcpServers.size)
        vault.deleteExternalMcpServer("tool")
        vault.saveBridgeConfig(LocalBridgeConfig())
        val state = reload().getVaultOnce()
        assertTrue(state.externalMcpServers.isEmpty())
        assertFalse(state.bridgeConfig.enabled)
        assertTrue(state.bridgeConfig.bearerToken != oldToken)
        assertEquals("b", state.activeProfileId)
        assertEquals(10300, prefsRepo.preferencesFlow.first().dailyStepGoal)
        vault.saveProviderProfile(a)
        assertEquals("a", reload().getVaultOnce().activeProfileId)
        vault.resetProtectedVaultSecrets()
    }

    @Test
    fun issue166_storageUnavailableAndKeyInvalidation_failClosedAndRecoverWithoutDataLoss() : Unit = runBlocking {
        // Seed unrelated user preferences data to prove reset never harms non-AI data
        prefsRepo.setDailyStepGoal(12500)

        val fakeCipher = ControllableTestSecretCipher()
        val vault = AiVaultRepository(context, secretCipher = fakeCipher, requireProtectedStorage = true)
        vault.resetProtectedVaultSecrets()

        val secretKey = "sk-super-secret-value-9911"
        val profile = AiProviderProfile(
            id = "openai_1",
            name = "OpenAI",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-4o",
            apiKey = secretKey
        )

        // 1. Storage unavailable fails closed, throws VaultStorageException, never leaks secret
        fakeCipher.mode = ControllableTestSecretCipher.Mode.UNAVAILABLE
        val saveAttempt = runCatching { vault.saveProviderProfile(profile) }
        assertTrue(saveAttempt.isFailure)
        val err = saveAttempt.exceptionOrNull() as? VaultStorageException
        assertNotNull(err)
        assertEquals(VaultStorageErrorReason.STORAGE_UNAVAILABLE, err?.reason)
        assertFalse("Error message must never leak API key", err?.message.orEmpty().contains(secretKey))
        assertFalse(vault.storageStatus.value.isHealthy)

        // 2. Healthy save & roundtrip works
        fakeCipher.mode = ControllableTestSecretCipher.Mode.HEALTHY
        vault.saveProviderProfile(profile)
        val loaded = vault.vaultFlow.first()
        assertEquals(1, loaded.profiles.size)
        assertEquals(secretKey, loaded.profiles.first().apiKey)
        assertTrue(vault.storageStatus.value.isHealthy)

        // 3. Key invalidation surfaces actionable error without losing UserPreferences
        fakeCipher.mode = ControllableTestSecretCipher.Mode.INVALIDATED
        val invalidatedState = vault.vaultFlow.first()
        assertTrue(invalidatedState.profiles.isEmpty())
        assertFalse(vault.storageStatus.value.isHealthy)
        assertEquals(VaultStorageErrorReason.KEY_INVALIDATED, vault.storageStatus.value.errorReason)
        assertEquals(12500, prefsRepo.preferencesFlow.first().dailyStepGoal)

        // 4. Reset recovers cleanly without harming UserPreferences
        fakeCipher.mode = ControllableTestSecretCipher.Mode.HEALTHY
        vault.resetProtectedVaultSecrets()
        assertTrue(vault.storageStatus.value.isHealthy)
        assertEquals(12500, prefsRepo.preferencesFlow.first().dailyStepGoal)
        vault.saveProviderProfile(profile.copy(id = "openai_2"))
        assertEquals(1, vault.vaultFlow.first().profiles.size)
    }

    // ============================================================================================
    // #167: Explicit transport & redirect policies for integrations
    // ============================================================================================

    @Test
    fun issue167_endpointValidator_matchesPackagedNetworkSecurityConfigAndEnforcesHttps() {
        // 1. Parse the actual packaged res/xml/network_security_config.xml resource
        var baseCleartextPermitted: Boolean? = null
        val xmlCleartextDomains = mutableSetOf<String>()
        var inCleartextDomainConfig = false
        val parser = context.resources.getXml(R.xml.network_security_config)
        var event = parser.eventType
        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            when (event) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "base-config" -> {
                            baseCleartextPermitted = parser.getAttributeBooleanValue(null, "cleartextTrafficPermitted", true)
                        }
                        "domain-config" -> {
                            inCleartextDomainConfig = parser.getAttributeBooleanValue(null, "cleartextTrafficPermitted", false)
                        }
                        "domain" -> if (inCleartextDomainConfig) {
                            assertFalse(
                                "Cleartext domain-config entries must not enable includeSubdomains",
                                parser.getAttributeBooleanValue(null, "includeSubdomains", false)
                            )
                            xmlCleartextDomains.add(parser.nextText().trim().lowercase())
                        }
                    }
                }
                org.xmlpull.v1.XmlPullParser.END_TAG -> {
                    if (parser.name == "domain-config") {
                        inCleartextDomainConfig = false
                    }
                }
            }
            event = parser.next()
        }

        assertEquals("Packaged base-config must block cleartext traffic globally", false, baseCleartextPermitted)
        assertEquals(
            "App transport policy cleartext allowlist must match packaged network_security_config.xml 1-to-1",
            xmlCleartextDomains,
            IntegrationTransportPolicy.PACKAGED_CLEARTEXT_HOSTS
        )

        // 2. Every built-in AI provider default URL must be valid AND permitted by packaged network policy
        for (providerType in AiProviderType.entries) {
            val allowLocal = providerType == AiProviderType.OLLAMA ||
                providerType == AiProviderType.LM_STUDIO ||
                providerType == AiProviderType.OPENAI_COMPATIBLE
            val result = AiUrlValidator.validateEndpoint(providerType.defaultBaseUrl, allowLocalHttp = allowLocal)
            assertTrue("Default URL for $providerType must pass validation: ${providerType.defaultBaseUrl}", result.isSuccess)
            val uri = java.net.URI(providerType.defaultBaseUrl)
            if (uri.scheme.equals("http", ignoreCase = true)) {
                assertTrue(
                    "Cleartext default URL host '${uri.host}' for $providerType must be in packaged network_security_config.xml",
                    uri.host.lowercase() in xmlCleartextDomains
                )
            }
        }

        // 3. Remote AI providers & OpenFoodFacts reject http:// strictly
        assertTrue(
            IntegrationTransportPolicy.validateHttpEndpoint("http://api.openai.com/v1", IntegrationTransportPolicy.EndpointKind.REMOTE_AI_PROVIDER).isFailure
        )
        assertTrue(
            IntegrationTransportPolicy.validateHttpEndpoint("http://127.0.0.1:11434/v1", IntegrationTransportPolicy.EndpointKind.REMOTE_AI_PROVIDER).isFailure
        )
        assertTrue(
            IntegrationTransportPolicy.validateHttpEndpoint("http://world.openfoodfacts.org/api/v2", IntegrationTransportPolicy.EndpointKind.OPEN_FOOD_FACTS).isFailure
        )
        assertTrue(
            IntegrationTransportPolicy.validateHttpEndpoint("https://api.openai.com/v1", IntegrationTransportPolicy.EndpointKind.REMOTE_AI_PROVIDER).isSuccess
        )

        // 4. Local AI providers & external MCP servers allow ONLY packaged loopback cleartext hosts (and any valid HTTPS host)
        for (allowedHost in xmlCleartextDomains) {
            assertTrue(
                "Expected packaged cleartext host $allowedHost to be accepted for LOCAL_AI_PROVIDER",
                IntegrationTransportPolicy.validateHttpEndpoint(
                    "http://$allowedHost:11434/api",
                    IntegrationTransportPolicy.EndpointKind.LOCAL_AI_PROVIDER,
                    allowLocalCleartext = true
                ).isSuccess
            )
            assertTrue(
                "Expected packaged cleartext host $allowedHost to be accepted for EXTERNAL_MCP_SERVER",
                IntegrationTransportPolicy.validateHttpEndpoint(
                    "http://$allowedHost:8787/mcp",
                    IntegrationTransportPolicy.EndpointKind.EXTERNAL_MCP_SERVER,
                    allowLocalCleartext = true
                ).isSuccess
            )
        }
        assertTrue(
            IntegrationTransportPolicy.validateHttpEndpoint("https://192.168.1.50:11434/api", IntegrationTransportPolicy.EndpointKind.LOCAL_AI_PROVIDER, allowLocalCleartext = true).isSuccess
        )
        assertTrue(
            IntegrationTransportPolicy.validateHttpEndpoint("https://my-pc.local:11434/v1", IntegrationTransportPolicy.EndpointKind.LOCAL_AI_PROVIDER, allowLocalCleartext = true).isSuccess
        )

        // 5. Any cleartext host blocked by Android's network_security_config.xml MUST be rejected upfront
        val blockedCleartextUrls = listOf(
            "http://192.168.1.50:11434/api",
            "http://192.168.1.100:11434",
            "http://192.168.1.100:1234/v1",
            "http://10.0.0.5:8080/v1",
            "http://172.16.0.10:11434",
            "http://my-pc.local:11434",
            "http://127.0.0.2:11434",
            "http://[::1]:11434",
            "http://sub.localhost:11434",
            "http://example.com/api"
        )
        for (url in blockedCleartextUrls) {
            val localRes = IntegrationTransportPolicy.validateHttpEndpoint(
                url,
                IntegrationTransportPolicy.EndpointKind.LOCAL_AI_PROVIDER,
                allowLocalCleartext = true
            )
            assertTrue("Expected blocked cleartext URL to be rejected for LOCAL_AI_PROVIDER: $url", localRes.isFailure)
            val mcpRes = IntegrationTransportPolicy.validateHttpEndpoint(
                url,
                IntegrationTransportPolicy.EndpointKind.EXTERNAL_MCP_SERVER,
                allowLocalCleartext = true
            )
            assertTrue("Expected blocked cleartext URL to be rejected for EXTERNAL_MCP_SERVER: $url", mcpRes.isFailure)
        }
        assertTrue(
            IntegrationTransportPolicy.validateWssRelayEndpoint("ws://192.168.1.50:8787/tunnel", allowLocalWs = true).isFailure
        )
        assertTrue(
            IntegrationTransportPolicy.validateWssRelayEndpoint("ws://127.0.0.1:8787/tunnel", allowLocalWs = true).isSuccess
        )

        // 6. Metadata hosts and embedded credentials remain blocked even over HTTPS
        assertTrue(
            IntegrationTransportPolicy.validateHttpEndpoint("https://169.254.169.254/latest", IntegrationTransportPolicy.EndpointKind.EXTERNAL_MCP_SERVER).isFailure
        )
        assertTrue(
            IntegrationTransportPolicy.validateHttpEndpoint("https://user:pass@api.openai.com/v1", IntegrationTransportPolicy.EndpointKind.REMOTE_AI_PROVIDER).isFailure
        )
    }

    @Test
    fun issue167_authenticatedClientsBlockRedirectsAndReadOnlyClientAllowsSafeSameHostHttpsOnly() : Unit = runBlocking {
        // Authenticated client blocks 302 redirect downgrade and cross-host redirect
        val authRedirectHits = AtomicInteger(0)
        val authHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                authRedirectHits.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(302)
                    .message("Found")
                    .header("Location", "http://evil.example.com/steal")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val aiClient = UnifiedAiProviderClient(authHttp)
        val profile = AiProviderProfile(
            id = "p_redir",
            name = "OpenAI",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-4o",
            apiKey = "sk-secret"
        )
        val aiRes = aiClient.complete(profile, "sys", emptyList())
        assertTrue("Authenticated AI client must reject 302 redirects", aiRes.isFailure)
        assertEquals("Redirect must never be followed", 1, authRedirectHits.get())

        val mcpHits = AtomicInteger(0)
        val mcpHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                mcpHits.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(307)
                    .message("Temporary Redirect")
                    .header("Location", "https://other-host.example.com/mcp")
                    .body("".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val mcpClient = ExternalMcpClient(mcpHttp)
        val mcpRes = mcpClient.discoverTools(
            ExternalMcpServerConfig(
                id = "mcp_1",
                name = "Partner MCP",
                endpointUrl = "https://mcp.partner.example.com/mcp",
                authToken = "mcp-secret"
            )
        )
        assertTrue("External MCP client must reject redirects", mcpRes.isFailure)
        assertEquals("MCP redirect must never be followed", 1, mcpHits.get())

        // Read-only public client (OpenFoodFacts): allows safe same-host HTTPS redirect, blocks HTTP downgrade & off-domain
        val basePublicClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                when (chain.request().url.encodedPath) {
                    "/redirect-same" -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(302)
                        .message("Found")
                        .header("Location", "https://world.openfoodfacts.org/final-ok")
                        .body("".toResponseBody("application/json".toMediaType()))
                        .build()
                    "/final-ok" -> fakeJsonResponse(chain.request(), 200, """{"status":1}""")
                    "/redirect-downgrade" -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(302)
                        .message("Found")
                        .header("Location", "http://world.openfoodfacts.org/final-ok")
                        .body("".toResponseBody("application/json".toMediaType()))
                        .build()
                    "/redirect-offdomain" -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(302)
                        .message("Found")
                        .header("Location", "https://evil.example.com/final-ok")
                        .body("".toResponseBody("application/json".toMediaType()))
                        .build()
                    else -> fakeJsonResponse(chain.request(), 404, """{"status":0}""")
                }
            }
            .build()
        val publicClient = IntegrationTransportPolicy.hardenReadOnlyPublicClient(
            baseClient = basePublicClient,
            allowedHostSuffixes = setOf("openfoodfacts.org")
        )

        val safeResp = publicClient.newCall(
            Request.Builder().url("https://world.openfoodfacts.org/redirect-same").build()
        ).execute()
        assertEquals(200, safeResp.code)
        safeResp.close()

        val downgradeAttempt = runCatching<Response> {
            publicClient.newCall(
                Request.Builder().url("https://world.openfoodfacts.org/redirect-downgrade").build()
            ).execute()
        }
        assertTrue("HTTP downgrade redirect must be blocked", downgradeAttempt.isFailure)

        val offDomainAttempt = runCatching<Response> {
            publicClient.newCall(
                Request.Builder().url("https://world.openfoodfacts.org/redirect-offdomain").build()
            ).execute()
        }
        assertTrue("Off-domain redirect must be blocked", offDomainAttempt.isFailure)
    }

    // ============================================================================================
    // #168: App lock lifecycle, retry throttling, FLAG_SECURE, and backup boundaries
    // ============================================================================================

    @Test
    fun issue168_privacyLockThrottle_enforcesSteppedCooldownsAndResetsOnSuccess() {
        var state = PrivacyLockThrottleState()
        val t0 = 100_000L

        // Failures 1 & 2 do not trigger cooldown
        state = state.recordFailure(t0)
        assertEquals(1, state.failedAttempts)
        assertFalse(state.isLockedOut(t0))

        state = state.recordFailure(t0 + 1_000L)
        assertEquals(2, state.failedAttempts)
        assertFalse(state.isLockedOut(t0 + 1_000L))

        // 3rd failure -> 10s cooldown
        state = state.recordFailure(t0 + 2_000L)
        assertTrue(state.isLockedOut(t0 + 2_000L))
        assertEquals(10, state.remainingCooldownSeconds(t0 + 2_000L))
        assertFalse(state.isLockedOut(t0 + 12_500L))

        // 4th failure -> 15s cooldown
        state = state.recordFailure(t0 + 13_000L)
        assertEquals(15, state.remainingCooldownSeconds(t0 + 13_000L))

        // 5th failure -> 30s cooldown
        state = state.recordFailure(t0 + 30_000L)
        assertEquals(30, state.remainingCooldownSeconds(t0 + 30_000L))

        // 6th failure -> 60s cooldown
        state = state.recordFailure(t0 + 65_000L)
        assertEquals(60, state.remainingCooldownSeconds(t0 + 65_000L))

        // Success clears counter & cooldown
        state = state.reset()
        assertEquals(0, state.failedAttempts)
        assertFalse(state.isLockedOut(t0 + 65_000L))
    }

    @Test
    fun issue168_flagSecurePolicyAndBackupBoundaries_protectLockStateAndScreens() : Unit = runBlocking {
        // Screen protection policy enables FLAG_SECURE when locked, privacy lock active, or sensitive screen open
        assertTrue(PrivacyScreenProtectionPolicy.shouldApplySecureWindowFlag(privacyLockEnabled = true, hasPrivacyPin = true, isAppLocked = false, isViewingProtectedScreen = false))
        assertTrue(PrivacyScreenProtectionPolicy.shouldApplySecureWindowFlag(privacyLockEnabled = false, hasPrivacyPin = false, isAppLocked = true, isViewingProtectedScreen = false))
        assertTrue(PrivacyScreenProtectionPolicy.shouldApplySecureWindowFlag(privacyLockEnabled = false, hasPrivacyPin = false, isAppLocked = false, isViewingProtectedScreen = true))
        assertFalse(PrivacyScreenProtectionPolicy.shouldApplySecureWindowFlag(privacyLockEnabled = false, hasPrivacyPin = false, isAppLocked = false, isViewingProtectedScreen = false))

        try {
            // Configure local device privacy lock + PIN hash
            prefsRepo.setPrivacyLock(enabled = true, pinPlaintext = "2580")
            val beforeBackup = prefsRepo.preferencesFlow.first()
            assertTrue(beforeBackup.privacyLockEnabled)
            assertTrue(PinHashHelper.verifyPin("2580", beforeBackup.privacyPinHash))
            val localPinHash = beforeBackup.privacyPinHash

            // Export MUST NOT contain privacyLockEnabled or privacyPinHash
            val exportedJson = prefsRepo.exportBackupJson()
            assertFalse("Exported backup must omit privacyLockEnabled", exportedJson.has("privacyLockEnabled"))
            assertFalse("Exported backup must omit privacyPinHash", exportedJson.has("privacyPinHash"))

            // Restoring a legacy backup JSON that attempts to disable or overwrite the PIN MUST preserve local lock state
            val maliciousLegacyBackup = JSONObject()
                .put("dailyStepGoal", 14000)
                .put("privacyLockEnabled", false)
                .put("privacyPinHash", "")
            prefsRepo.restoreFromBackupJson(maliciousLegacyBackup)

            val afterRestore = prefsRepo.preferencesFlow.first()
            assertEquals(14000, afterRestore.dailyStepGoal)
            assertTrue("Restore must preserve destination device privacyLockEnabled", afterRestore.privacyLockEnabled)
            assertEquals("Restore must preserve destination device privacyPinHash", localPinHash, afterRestore.privacyPinHash)
        } finally {
            prefsRepo.setPrivacyLock(enabled = false, pinPlaintext = null)
        }
    }

    // ============================================================================================
    // #169: Least-privilege defaults for local bridge & relay operation
    // ============================================================================================

    @Test
    fun issue169_bridgeDefaultsMigrationAndExposureScopedSecurity() {
        // Clean install defaults are strictly least-privilege
        val clean = LocalBridgeConfig()
        assertFalse(clean.enabled)
        assertFalse(clean.bindLan)
        assertEquals(BridgeExposureMode.LOOPBACK, clean.exposureMode)
        assertTrue(clean.enforceHostHeader)

        // Legacy vault decoding without exposureMode disables legacy LAN and retains loopback
        val legacyLocal = AiVaultRepository.parseBridgeConfigJson(
            JSONObject().put("enabled", false).put("bindLan", false).put("port", 8787).toString()
        )
        assertEquals(BridgeExposureMode.LOOPBACK, legacyLocal.exposureMode)

        val legacyLan = AiVaultRepository.parseBridgeConfigJson(
            JSONObject().put("enabled", true).put("bindLan", true).put("port", 8787).toString()
        )
        assertEquals(BridgeExposureMode.LOOPBACK, legacyLan.exposureMode)
        assertFalse(legacyLan.enabled)
        assertFalse(legacyLan.bindLan)

        // Mode-scoped Origin & Host policies
        val loopbackConfig = LocalBridgeConfig(enabled = true, exposureMode = BridgeExposureMode.LOOPBACK)
        assertTrue(BridgeSecurityPolicy.isAllowedOrigin("http://127.0.0.1:8787", loopbackConfig))
        assertFalse(BridgeSecurityPolicy.isAllowedOrigin("http://192.168.1.25:8787", loopbackConfig))
        assertFalse(BridgeSecurityPolicy.isAllowedOrigin("https://evil.example.com", loopbackConfig))
        assertNotNull(BridgeSecurityPolicy.validateHostHeader(mapOf("host" to "192.168.1.25:8787"), loopbackConfig, "HTTP"))
        assertFalse(BridgeSecurityPolicy.isTransportPermitted("TUNNEL (frank.coremetric.io)", loopbackConfig))

        val lanConfig = LocalBridgeConfig(enabled = true, bindLan = true, exposureMode = BridgeExposureMode.WIFI_LAN)
        assertFalse(BridgeSecurityPolicy.isAllowedOrigin("http://192.168.1.25:8787", lanConfig))
        assertFalse(BridgeSecurityPolicy.isAllowedOrigin("https://evil.example.com", lanConfig))
        assertFalse(BridgeSecurityPolicy.isTransportPermitted("TUNNEL (frank.coremetric.io)", lanConfig))

        val cloudConfig = LocalBridgeConfig(
            enabled = true,
            exposureMode = BridgeExposureMode.CLOUD_DOMAIN,
            usernameHandle = "frank",
            baseDomain = "coremetric.io"
        )
        assertTrue(BridgeSecurityPolicy.isAllowedOrigin("https://frank.coremetric.io", cloudConfig))
        assertFalse(BridgeSecurityPolicy.isAllowedOrigin("http://frank.coremetric.io", cloudConfig))
        assertTrue(BridgeSecurityPolicy.isTransportPermitted("TUNNEL (frank.coremetric.io)", cloudConfig))

        // Hardened Worker reference script enforces tokenFingerprint, Bearer header, and body limit
        val workerScript = CoreMetricCloudTunnelClient.buildStatelessEdgeWorkerReferenceScript("coremetric.io")
        assertTrue(workerScript.contains("tokenFingerprint"))
        assertTrue(workerScript.contains("Authorization"))
        assertTrue(workerScript.contains("MAX_BODY_BYTES = 262144"))
    }

    // ============================================================================================
    // #170: Meaningful approval for external AI actions and grocery changes
    // ============================================================================================

    @Test
    fun issue170_externalMcpToolRequiresExplicitApprovalAndExecutesAtMostOnce() : Unit = runBlocking {
        val nowMs = AtomicLong(1_000_000L)
        val mcpExecutionCount = AtomicInteger(0)
        val externalServer = ExternalMcpServerConfig(
            id = "srv_calendar",
            name = "FitnessCalendar",
            endpointUrl = "https://mcp.calendar.example.com/mcp",
            authToken = "ext-token-123",
            enabled = true,
            cachedTools = listOf(
                McpToolDefinition(
                    name = "create_event",
                    description = "Create a workout calendar event",
                    inputSchemaJson = """{"type":"object"}"""
                )
            )
        )

        val fakeAiHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val reply = """Sure, I can schedule your leg day. <mcp_call server="FitnessCalendar" tool="create_event">{"title":"Leg Day","hour":18}</mcp_call>"""
                val body = JSONObject().put(
                    "choices",
                    JSONArray().put(JSONObject().put("message", JSONObject().put("content", reply)))
                ).toString()
                fakeJsonResponse(chain.request(), 200, body)
            }
            .build()

        val fakeMcpHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val reqBuf = okio.Buffer()
                chain.request().body?.writeTo(reqBuf)
                val reqBody = reqBuf.readUtf8()
                val rpcMethod = runCatching { JSONObject(reqBody).optString("method") }.getOrDefault("")
                if (rpcMethod == "tools/call") {
                    mcpExecutionCount.incrementAndGet()
                }
                val rpc = JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", JSONObject(reqBody).opt("id"))
                    .put("result", when (rpcMethod) {
                        "initialize" -> JSONObject("""{"protocolVersion":"2025-03-26","capabilities":{"tools":{}}}""")
                        "notifications/initialized" -> JSONObject()
                        else -> JSONObject().put("content", JSONArray()
                            .put(JSONObject().put("type", "text").put("text", "Calendar event created")))
                    })
                fakeJsonResponse(chain.request(), 200, rpc.toString())
            }
            .build()

        val externalMcpClient = ExternalMcpClient(fakeMcpHttp)
        val coordinator = AgentApprovalCoordinator(
            repository = repo,
            prefsRepo = prefsRepo,
            externalMcpClient = externalMcpClient,
            externalServersProvider = { listOf(externalServer) },
            clockMs = { nowMs.get() },
            approvalTtlMs = 60_000L
        )
        val orchestrator = AiCoachOrchestrator(
            context = context,
            repository = repo,
            providerClient = UnifiedAiProviderClient(fakeAiHttp),
            externalMcpClient = externalMcpClient,
            approvalCoordinator = coordinator
        )
        val profile = AiProviderProfile(
            id = "p_coach",
            name = "Coach",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-4o",
            apiKey = "sk-coach"
        )

        // 1. Coach turn with <mcp_call> MUST NOT execute the external tool automatically
        val turn = orchestrator.sendCoachTurn(
            profile = profile,
            history = emptyList(),
            userMessage = "Schedule leg day at 6pm",
            prefs = UserPreferences(),
            contextOptions = AiContextOptions(includeExternalMcpTools = true),
            externalServers = listOf(externalServer)
        ).getOrThrow()

        assertEquals("External MCP tool must NEVER auto-execute during chat", 0, mcpExecutionCount.get())
        assertEquals(1, turn.createdProposalIds.size)
        assertTrue(turn.toolCallSummary.orEmpty().contains("Approval required", ignoreCase = true))

        val proposal = coordinator.getWriteStatus(turn.createdProposalIds.first())!!
        assertEquals(PendingWriteActionType.EXTERNAL_MCP_TOOL, proposal.actionType)
        assertTrue(proposal.destination.contains("FitnessCalendar"))
        assertTrue(proposal.scope.contains("create_event"))

        // 2. Concurrent approve calls execute AT MOST ONCE
        val results = listOf(
            async { coordinator.approveWrite(proposal.id) },
            async { coordinator.approveWrite(proposal.id) },
            async { coordinator.approveWrite(proposal.id) }
        ).awaitAll()

        assertEquals("Concurrent approve calls must execute exactly once", 1, mcpExecutionCount.get())
        assertEquals(1, results.count { it.isSuccess })
        assertEquals(2, results.count { it.isFailure })
        assertEquals(ApprovalStatus.APPROVED, coordinator.getWriteStatus(proposal.id)?.status)
        assertTrue(coordinator.getWriteStatus(proposal.id)?.executionResult.orEmpty().contains("Calendar event created"))

        // 3. Rejection executes zero times
        val rejectedProposal = coordinator.enqueueWrite(
            source = "AI Coach",
            actionType = PendingWriteActionType.EXTERNAL_MCP_TOOL,
            title = "Run create_event",
            summary = "Reject test",
            payloadJson = JSONObject()
                .put("serverId", externalServer.id)
                .put("serverName", externalServer.name)
                .put("toolName", "create_event")
                .put("arguments", JSONObject().put("title", "Should Not Run"))
                .toString()
        )
        coordinator.rejectWrite(rejectedProposal.id)
        assertTrue(coordinator.approveWrite(rejectedProposal.id).isFailure)
        assertEquals(1, mcpExecutionCount.get())

        // 4. Editing a pending proposal invalidates the old ID so stale approval cannot execute
        val editable = coordinator.enqueueWrite(
            source = "AI Coach",
            actionType = PendingWriteActionType.LOG_WATER,
            title = "Add 250 mL",
            summary = "Water",
            payloadJson = JSONObject().put("amountMl", 250).toString()
        )
        val edited = coordinator.editPendingWrite(
            id = editable.id,
            newTitle = "Add 500 mL",
            newPayloadJson = JSONObject().put("amountMl", 500).toString()
        )
        assertNotNull(edited)
        assertNotEquals(editable.id, edited!!.id)
        assertEquals(ApprovalStatus.INVALIDATED, coordinator.getWriteStatus(editable.id)?.status)
        assertTrue("Invalidated proposal must not execute", coordinator.approveWrite(editable.id).isFailure)

        // 5. Expired proposals refuse execution
        nowMs.addAndGet(120_000L)
        val expiredAttempt = coordinator.approveWrite(edited.id)
        assertTrue("Expired proposal must fail execution", expiredAttempt.isFailure)
        assertEquals(ApprovalStatus.EXPIRED, coordinator.getWriteStatus(edited.id)?.status)

        coordinator.shutdown()
    }

    // ============================================================================================
    // #171: Bound bridge resource use & clean up interrupted requests
    // ============================================================================================

    @Test
    fun issue171_bridgeRejectsOversizedRequestsEnforcesConcurrencyCapAndCleansUpOnStop() : Unit = runBlocking {
        val port = findFreePort()
        val coordinator = AgentApprovalCoordinator(repo, prefsRepo)
        val server = LocalMcpRestBridgeServer(
            repository = repo,
            approvalCoordinator = coordinator,
            maxConcurrentConnections = 2,
            socketReadTimeoutMs = 600,
            requestDispatchTimeoutMs = 1_000L
        )
        try {
            server.applyConfig(
                LocalBridgeConfig(
                    enabled = true,
                    bindLan = false,
                    port = port,
                    bearerToken = "cm_test_token_1234567890",
                    exposureMode = BridgeExposureMode.LOOPBACK
                )
            )
            // Wait briefly for listener socket to enter RUNNING
            var waitTries = 0
            while (!server.runtimeState.value.isRunning && waitTries++ < 40) {
                delay(25)
            }
            assertTrue("Local bridge should be listening", server.runtimeState.value.isRunning)

            suspend fun awaitConnections(count: Int) {
                withTimeout(2_000L) {
                    while (server.activeClientJobCount() != count) delay(10)
                }
            }

            // 1. Check saturation before any previous request can still hold a slot (2 held sockets -> 3rd gets immediate 503 Service Unavailable)
            val held1 = Socket("127.0.0.1", port)
            val held2 = Socket("127.0.0.1", port)
            try {
                // Send partial headers so both slots stay occupied
                held1.getOutputStream().write("GET /api/v1/health HTTP/1.1\r\n".toByteArray())
                held1.getOutputStream().flush()
                held2.getOutputStream().write("GET /api/v1/health HTTP/1.1\r\n".toByteArray())
                held2.getOutputStream().flush()
                awaitConnections(2)

                val busyResp = sendRawHttp(port, "GET /api/v1/health HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n\r\n")
                assertTrue("Expected 503 when saturated, got: $busyResp", busyResp.startsWith("HTTP/1.1 503"))
            } finally {
                runCatching { held1.close() }
                runCatching { held2.close() }
            }

            awaitConnections(0)

            // 2. Oversized request line -> 414 URI Too Long
            val hugePath = "/api/v1/" + "a".repeat(BridgeResourceBudgets.MAX_REQUEST_LINE_BYTES + 128)
            val uriTooLongResp = sendRawHttp(port, "GET $hugePath HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n\r\n")
            assertTrue("Expected 414, got: $uriTooLongResp", uriTooLongResp.startsWith("HTTP/1.1 414"))

            // 3. Too many headers -> 431 Request Header Fields Too Large
            val tooManyHeaders = buildString {
                append("GET /api/v1/health HTTP/1.1\r\nHost: 127.0.0.1:$port\r\n")
                for (i in 1..70) append("X-Test-$i: v\r\n")
                append("\r\n")
            }
            val headersTooLargeResp = sendRawHttp(port, tooManyHeaders)
            assertTrue("Expected 431, got: $headersTooLargeResp", headersTooLargeResp.startsWith("HTTP/1.1 431"))

            // 4. Oversized Content-Length -> 413 Payload Too Large (rejected pre-allocation without sending body)
            val hugeLenResp = sendRawHttp(
                port,
                "POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nContent-Length: ${BridgeResourceBudgets.MAX_BODY_BYTES + 1}\r\n\r\n"
            )
            assertTrue("Expected 413, got: $hugeLenResp", hugeLenResp.startsWith("HTTP/1.1 413"))

            // 5. Negative Content-Length -> 400 Bad Request
            val negLenResp = sendRawHttp(
                port,
                "POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nContent-Length: -5\r\n\r\n"
            )
            assertTrue("Expected 400, got: $negLenResp", negLenResp.startsWith("HTTP/1.1 400"))

            // 6. Oversized chunked body -> 413 Payload Too Large (rejected before allocating huge chunk)
            val hugeChunkHex = (BridgeResourceBudgets.MAX_BODY_BYTES + 64).toString(16)
            val chunkedTooLargeResp = sendRawHttp(
                port,
                "POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nTransfer-Encoding: chunked\r\n\r\n$hugeChunkHex\r\n"
            )
            assertTrue("Expected 413 for chunked body, got: $chunkedTooLargeResp", chunkedTooLargeResp.startsWith("HTTP/1.1 413"))

            // 7. MCP session map remains strictly bounded
            repeat(BridgeResourceBudgets.MAX_ACTIVE_MCP_SESSIONS + 25) { i ->
                val initResp = server.dispatchHttpRequest(
                    BridgeIncomingRequest(
                        method = "POST",
                        path = "/mcp",
                        headers = mapOf(
                            "host" to "127.0.0.1:$port",
                            "authorization" to "Bearer cm_test_token_1234567890"
                        ),
                        body = """{"jsonrpc":"2.0","id":"$i","method":"initialize","params":{}}"""
                    )
                )
                assertEquals(200, initResp.statusCode)
            }
            assertTrue(
                "Active MCP sessions must stay bounded at <= ${BridgeResourceBudgets.MAX_ACTIVE_MCP_SESSIONS}",
                server.activeMcpSessionCount() <= BridgeResourceBudgets.MAX_ACTIVE_MCP_SESSIONS
            )

            // 8. Stop cleans up active client jobs & sockets promptly
            awaitConnections(0)
            val stalled = Socket("127.0.0.1", port)
            stalled.getOutputStream().write("GET /api/v1/health HTTP/1.1\r\n".toByteArray())
            stalled.getOutputStream().flush()
            awaitConnections(1)
            server.stop()
            assertEquals("All in-flight client jobs must be cleared on stop()", 0, server.activeClientJobCount())
            runCatching { stalled.close() }
        } finally {
            server.shutdown()
            coordinator.shutdown()
        }
    }

    @Test
    fun issue171_localSlotReturnsExactlyOnceEvenIfClientFinishesInlineOrNeverStarts() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val jobs = java.util.concurrent.ConcurrentHashMap.newKeySet<Job>()
        val slot = kotlinx.coroutines.sync.Semaphore(1)
        var releases = 0
        fun launchClient(handle: suspend () -> Unit): Job {
            check(slot.tryAcquire())
            return scope.launchTrackedBridgeRequest(jobs, onFinished = {
                releases++
                slot.release()
            }, handle = handle)
        }
        try {
            repeat(64) {
                val done = launchClient { check(jobs.size == 1) }
                assertTrue(done.isCompleted && !done.isCancelled)
                assertTrue(jobs.isEmpty())
                assertEquals(1, slot.availablePermits)
            }
            val waiting = launchClient { awaitCancellation() }
            assertEquals(0, slot.availablePermits)
            scope.cancel()
            waiting.join()
            var ran = false
            val skipped = launchClient { ran = true }
            skipped.join()
            assertFalse(ran)
            assertTrue(jobs.isEmpty())
            assertEquals(1, slot.availablePermits)
            assertEquals(66, releases)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun issue171_immediateTunnelCompletionAndCancellationNeverLeakARequest(): Unit = runBlocking {
        // Unconfined completes inline before launch returns, the failing order from the full suite.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val active = java.util.concurrent.ConcurrentHashMap.newKeySet<Job>()
        try {
            var trackedAtEntry = 0
            repeat(64) {
                val done = scope.launchTrackedBridgeRequest(active) {
                    if (active.size == 1) trackedAtEntry++
                }
                assertTrue(done.isCompleted)
                assertFalse(done.isCancelled)
                assertTrue(active.isEmpty())
            }
            assertEquals(64, trackedAtEntry)
            val pending = scope.launchTrackedBridgeRequest(active) { awaitCancellation() }
            assertEquals(setOf(pending), active)
            scope.cancel()
            pending.join()
            assertTrue(pending.isCancelled)
            assertTrue(active.isEmpty())
            var started = false
            val skipped = scope.launchTrackedBridgeRequest(active) { started = true }
            skipped.join()
            assertTrue(skipped.isCancelled)
            assertFalse(started)
            assertTrue(active.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun issue171_tunnelClientTimesOutSlowHandlerAndCancelsOnDisconnect() : Unit = runBlocking {
        val sentFrames = mutableListOf<String>()
        val responseLatch = CountDownLatch(1)
        var capturedListener: WebSocketListener? = null
        val fakeSocket = object : WebSocket {
            override fun request(): Request = Request.Builder().url("https://relay.coremetric.io").build()
            override fun queueSize(): Long = 0L
            override fun send(text: String): Boolean {
                sentFrames.add(text)
                if (text.contains("\"http_response\"")) {
                    responseLatch.countDown()
                }
                return true
            }
            override fun send(bytes: okio.ByteString): Boolean = true
            override fun close(code: Int, reason: String?): Boolean = true
            override fun cancel() {}
        }

        val tunnel = CoreMetricCloudTunnelClient(
            requestDispatcher = {
                delay(5_000L)
                BridgeHttpResponse(200, "OK", "{}")
            },
            onAudit = { _, _, _ -> },
            registrationTimeoutMs = 5_000L,
            webSocketFactory = { _, listener ->
                capturedListener = listener
                fakeSocket
            },
            requestDispatchTimeoutMs = 150L
        )
        try {
            tunnel.connect(
                LocalBridgeConfig(
                    enabled = true,
                    exposureMode = BridgeExposureMode.CLOUD_DOMAIN,
                    usernameHandle = "frank",
                    baseDomain = "coremetric.io",
                    relayGatewayUrl = "wss://relay.coremetric.io/v1/tunnel/connect",
                    bearerToken = "cm_test_token_1234567890"
                )
            )
            val fakeOpenResp = Response.Builder()
                .request(Request.Builder().url("https://relay.coremetric.io").build())
                .protocol(Protocol.HTTP_1_1)
                .code(101)
                .message("Switching Protocols")
                .body("".toResponseBody("text/plain".toMediaType()))
                .build()
            val listener = requireNotNull(capturedListener)
            listener.onOpen(fakeSocket, fakeOpenResp)
            listener.onMessage(fakeSocket, """{"type":"tunnel_registered"}""")
            listener.onMessage(
                fakeSocket,
                """{"type":"http_request","requestId":"req_slow","method":"GET","path":"/api/v1/summary/today","headers":{},"body":""}"""
            )

            assertTrue("Slow tunnel request must time out cleanly", responseLatch.await(2, TimeUnit.SECONDS))
            val timeoutFrame = sentFrames.last { it.contains("\"http_response\"") }
            val parsed = JSONObject(timeoutFrame)
            assertEquals(504, parsed.getInt("statusCode"))
            assertTrue(parsed.getString("body").contains("timed out", ignoreCase = true))
        } finally {
            tunnel.shutdown()
        }
    }

    // ============================================================================================
    // Helpers
    // ============================================================================================

    private fun createSyntheticJpegBytes(width: Int, height: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(40, 120, 80))
        val paint = Paint().apply { color = Color.RED }
        canvas.drawRect(0f, 0f, width / 2f, height / 2f, paint)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun fakeJsonResponse(request: Request, code: Int, json: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(json.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    private fun findFreePort(): Int = ServerSocket(0).use { it.localPort }

    private fun sendRawHttp(port: Int, rawRequest: String): String {
        Socket().use { sock ->
            sock.connect(InetSocketAddress("127.0.0.1", port), 1_500)
            sock.soTimeout = 2_000
            val out = sock.getOutputStream()
            out.write(rawRequest.toByteArray(Charsets.UTF_8))
            out.flush()
            val baos = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            val input = sock.getInputStream()
            try {
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    baos.write(buf, 0, read)
                }
            } catch (_: java.net.SocketException) {
                // Peer may close immediately after sending a 4xx/5xx rejection response
            }
            return baos.toString(Charsets.UTF_8.name())
        }
    }

    private class ControllableTestSecretCipher : SecretStorageCipher {
        enum class Mode { HEALTHY, UNAVAILABLE, INVALIDATED }

        @Volatile
        var mode: Mode = Mode.HEALTHY

        override val isProtected: Boolean = true

        override fun encrypt(plainText: String): Result<String> {
            return when (mode) {
                Mode.HEALTHY -> Result.success("fake_enc:" + Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
                Mode.UNAVAILABLE -> Result.failure(
                    VaultStorageException(VaultStorageErrorReason.STORAGE_UNAVAILABLE, "Secure device storage is unavailable.")
                )
                Mode.INVALIDATED -> Result.failure(
                    VaultStorageException(VaultStorageErrorReason.KEY_INVALIDATED, "Device encryption key was invalidated.")
                )
            }
        }

        override fun decrypt(cipherText: String): Result<String> {
            if (cipherText.isEmpty()) return Result.success("")
            return when (mode) {
                Mode.HEALTHY -> {
                    val raw = cipherText.removePrefix("fake_enc:")
                    Result.success(String(Base64.decode(raw, Base64.NO_WRAP), Charsets.UTF_8))
                }
                Mode.UNAVAILABLE -> Result.failure(
                    VaultStorageException(VaultStorageErrorReason.STORAGE_UNAVAILABLE, "Secure device storage is unavailable.")
                )
                Mode.INVALIDATED -> Result.failure(
                    VaultStorageException(VaultStorageErrorReason.KEY_INVALIDATED, "Device encryption key was invalidated.")
                )
            }
        }

        override fun resetProtectedKey(): Result<Unit> {
            return if (mode == Mode.UNAVAILABLE) {
                Result.failure(VaultStorageException(VaultStorageErrorReason.STORAGE_UNAVAILABLE, "Secure device storage is unavailable."))
            } else {
                Result.success(Unit)
            }
        }
    }
}
