package app.rynpace.github

import app.rynpace.github.data.ai.AiTransferReview
import app.rynpace.github.data.ai.privacyControls
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.robolectric.shadows.ShadowLooper
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AiCoachOrchestrator
import app.rynpace.github.data.ai.AiVaultRepository
import app.rynpace.github.data.ai.ExternalMcpClient
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.PendingWriteActionType
import app.rynpace.github.data.ai.SubscribedAiApp
import app.rynpace.github.data.ai.SubscriptionAiBridge
import app.rynpace.github.data.ai.UnifiedAiProviderClient
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.ai.AiCoachViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SubscriptionAiBridgeTest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repo: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var vaultRepo: AiVaultRepository
    private lateinit var coordinator: AgentApprovalCoordinator
    private lateinit var bridgeServer: LocalMcpRestBridgeServer

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = CoreMetricRepository(db, OpenFoodFactsApi.create())
        prefsRepo = UserPreferencesRepository(context)
        vaultRepo = AiVaultRepository(context)
        coordinator = AgentApprovalCoordinator(repo, prefsRepo)
        bridgeServer = LocalMcpRestBridgeServer(repo, coordinator)
    }

    @After
    fun tearDown() {
        bridgeServer.shutdown()
        coordinator.shutdown()
        db.close()
    }

    @Test
    fun handoffPrompt_embedsLiveSnapshotAndActionTagsForAllThreeSubscriptions() {
        val snapshot = "Today Fuel: 1420 / 2400 kcal | Protein 110/180g"
        SubscribedAiApp.entries.forEach { app ->
            val prompt = SubscriptionAiBridge.buildHandoffPrompt(
                app = app,
                liveFitnessSnapshot = snapshot,
                userRequest = "Give me a high-protein dinner"
            )
            assertTrue(prompt.contains(app.displayName))
            assertTrue(prompt.contains("1420 / 2400 kcal"))
            assertTrue(prompt.contains("Give me a high-protein dinner"))
            assertTrue(prompt.contains("<rynpace_propose type=\"LOG_FOOD\">"))
        }
    }

    @Test
    fun parseExternalReply_extractsSanitizesClampsAndSupportsFencedJsonFallback() {
        val replyWithTags = """
            Great job hitting your training today! Here is your post-workout meal and hydration:
            <coremetric_propose type="LOG_FOOD">{"name":"3 Boiled Eggs & Toast","calories":390,"proteinG":26,"carbsG":28,"fatG":17,"servingGrams":220,"mealSlot":"SNACK"}</coremetric_propose>
            <coremetric_propose type="LOG_WATER">{"amountMl":99999}</coremetric_propose>
            <coremetric_propose type="LOG_FOOD">not valid json</coremetric_propose>
        """.trimIndent()

        val parsed = SubscriptionAiBridge.parseExternalReply(replyWithTags)
        assertEquals(2, parsed.proposals.size)
        assertEquals(1, parsed.skippedCount)
        assertTrue(parsed.cleanedText.contains("Great job hitting your training today!"))
        assertEquals(PendingWriteActionType.LOG_FOOD, parsed.proposals[0].actionType)
        assertEquals(PendingWriteActionType.LOG_WATER, parsed.proposals[1].actionType)
        // Clamped to safe maximum 5000 mL
        assertEquals(5000, JSONObject(parsed.proposals[1].payloadJson).getInt("amountMl"))

        // Fenced JSON fallback (e.g. if Gemini/ChatGPT outputs markdown ```json``` block instead of tag)
        val fencedReply = """
            Here is your upper workout log:
            ```json
            {"title":"Upper Power","durationMinutes":50,"sets":[{"exerciseName":"Incline Press","muscleGroup":"Chest","weightKg":70,"reps":8}]}
            ```
        """.trimIndent()
        val parsedFallback = SubscriptionAiBridge.parseExternalReply(fencedReply)
        assertEquals(1, parsedFallback.proposals.size)
        assertEquals(PendingWriteActionType.LOG_WORKOUT, parsedFallback.proposals[0].actionType)
    }

    @Test
    fun directHandoffOnlySharesWithTheChosenPackageAndLeavesTheClipboardAlone() {
        val targetApp = SubscribedAiApp.CHATGPT
        val prompt = "Synthetic training check-in"
        val target = android.content.Intent(android.content.Intent.ACTION_SEND)
            .setType("text/plain").setPackage(targetApp.packageName)
        val receiver = android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = targetApp.packageName
                name = "SyntheticShare"
                exported = true
                applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = targetApp.packageName }
            }
        }
        org.robolectric.Shadows.shadowOf(context.packageManager).addResolveInfoForIntent(target, receiver)
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        manager.setPrimaryClip(android.content.ClipData.newPlainText("Existing", "keep"))
        val result = SubscriptionAiBridge.launchSubscribedApp(context, targetApp, prompt)
        assertEquals(app.rynpace.github.data.ai.AppLaunchOutcome.SHARED_TO_NATIVE_APP, result)
        val sent = org.robolectric.Shadows.shadowOf(context.applicationContext as android.app.Application).nextStartedActivity
        assertEquals(targetApp.packageName, sent.`package`)
        assertEquals(prompt, sent.getStringExtra(android.content.Intent.EXTRA_TEXT))
        assertEquals("keep", manager.primaryClip?.getItemAt(0)?.text.toString())
    }

    @Test
    fun approvedFallbackProtectsThePromptOnTheClipboard() {
        val prompt = "Synthetic recovery check-in"
        val result = SubscriptionAiBridge.launchSubscribedApp(context, SubscribedAiApp.CHATGPT, prompt)
        assertTrue(result != app.rynpace.github.data.ai.AppLaunchOutcome.SHARED_TO_NATIVE_APP)
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = requireNotNull(manager.primaryClip)
        assertEquals(prompt, clip.getItemAt(0).text.toString())
        assertTrue(clip.description.extras?.getBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE) == true)
    }

    @Test
    fun issue44_assistantReceivesOnlyReviewedTextAndRevocationCancelsPendingTransfer(): Unit = runBlocking {
        val review = AiTransferReview()
        val provider = UnifiedAiProviderClient(transferReview = review)
        val orchestrator = AiCoachOrchestrator(context = context, repository = repo, providerClient = provider,
            externalMcpClient = ExternalMcpClient(), approvalCoordinator = coordinator)
        val vm = AiCoachViewModel(vaultRepository = vaultRepo, providerClient = provider,
            externalMcpClient = ExternalMcpClient(), bridgeServer = bridgeServer,
            approvalCoordinator = coordinator, orchestrator = orchestrator)
        val prefs = prefsRepo.preferencesFlow.first().copy(dietaryAlerts = setOf("synthetic-alert-9"))
        suspend fun awaitCondition(done: () -> Boolean) {
            withTimeout(15000) {
                while (!done()) {
                    ShadowLooper.idleMainLooper()
                    delay(10)
                }
            }
        }
        var handoff: String? = null
        vm.updateContextOptions { it.copy(includeDietaryAlerts = true) }
        vm.prepareSubscriptionHandoffPrompt(SubscribedAiApp.CHATGPT, "Lunch", prefs) { handoff = it }
        awaitCondition { review.pending.value != null }
        val stale = review.pending.value!!
        assertTrue(stale.data.messages.single().text.contains("synthetic-alert-9"))
        vm.updateContextOptions { it.copy(includeDietaryAlerts = false) }
        review.respond(stale, true)
        ShadowLooper.idleMainLooper()
        assertTrue(handoff == null)
        for (app in SubscribedAiApp.entries) {
            handoff = null
            vm.prepareSubscriptionHandoffPrompt(app, "Snack", prefs) { handoff = it }
            awaitCondition { review.pending.value != null }
            val current = review.pending.value!!
            assertEquals(app.displayName, current.data.destination)
            assertEquals(app.privacyControls(), current.data.policyUrl)
            val approved = current.data.messages.single().text
            assertTrue("Snack" in approved && "synthetic-alert-9" !in approved)
            assertTrue(handoff == null)
            review.respond(current, true)
            awaitCondition { handoff != null }
            assertEquals(approved, handoff)
        }
    }

    @Test
    fun viewModelImportAndVaultPreference_gateBehindApprovalQueueAndPersistAppChoice() = runBlocking {
        vaultRepo.setPreferredSubscribedApp(SubscribedAiApp.CLAUDE)
        assertEquals(SubscribedAiApp.CLAUDE, vaultRepo.vaultFlow.first().preferredSubscribedApp)

        val orchestrator = AiCoachOrchestrator(
            context = context,
            repository = repo,
            providerClient = UnifiedAiProviderClient(),
            externalMcpClient = ExternalMcpClient(),
            approvalCoordinator = coordinator
        )
        val vm = AiCoachViewModel(
            vaultRepository = vaultRepo,
            providerClient = UnifiedAiProviderClient(),
            externalMcpClient = ExternalMcpClient(),
            bridgeServer = bridgeServer,
            approvalCoordinator = coordinator,
            orchestrator = orchestrator
        )

        val sharedReply = """
            Solid dinner pick to hit protein!
            <coremetric_propose type="LOG_FOOD">{"name":"Grilled Salmon Bowl","calories":620,"proteinG":48,"carbsG":46,"fatG":24,"servingGrams":360,"mealSlot":"DINNER"}</coremetric_propose>
        """.trimIndent()

        var callbackMsg = ""
        vm.importSubscriptionReply(sharedReply, SubscribedAiApp.CLAUDE) { callbackMsg = it }

        assertTrue(callbackMsg.contains("Imported 1 action(s)"))
        assertEquals(1, coordinator.pendingWrites.value.size)
        assertEquals("Claude Subscription", coordinator.pendingWrites.value.first().source)
        // Verify nothing was silently written to Room prior to explicit user approval
        val today = app.rynpace.github.data.CoreMetricDomain.todayDateKey()
        assertEquals(0, repo.observeFoodLogsForDate(today).first().size)

        // Now user explicitly approves the queued item
        val approveRes = coordinator.approveWrite(coordinator.pendingWrites.value.first().id)
        assertTrue(approveRes.isSuccess)
        assertEquals(1, repo.observeFoodLogsForDate(today).first().size)
        assertEquals("Grilled Salmon Bowl", repo.observeFoodLogsForDate(today).first().first().name)
    }

    @Test
    fun connectorBlueprints_includeDomainAndActionFormat() {
        val gptInstructions = SubscriptionAiBridge.buildChatGptCustomGptInstructions("frank.coremetric.io")
        assertTrue(gptInstructions.contains("frank.coremetric.io"))
        assertTrue(gptInstructions.contains("getTodaySummary"))
        assertTrue(gptInstructions.contains("getMuscleRecovery"))

        val gemInstructions = SubscriptionAiBridge.buildGeminiGemInstructions()
        assertTrue(gemInstructions.contains("<rynpace_propose type=\"LOG_FOOD\">"))
        assertTrue(gemInstructions.contains("APPLY_WEEKLY_SPLIT"))
    }
}
