package app.rynpace.github

import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.AiChatMessage
import app.rynpace.github.data.ai.AiCoachOrchestrator
import app.rynpace.github.data.ai.AiContextOptions
import app.rynpace.github.data.ai.AiMessageRole
import app.rynpace.github.data.ai.AiProviderProfile
import app.rynpace.github.data.ai.AiProviderRequestAdapter
import app.rynpace.github.data.ai.AiProviderType
import app.rynpace.github.data.ai.AiRequestMessage
import app.rynpace.github.data.ai.AiVaultRepository
import app.rynpace.github.data.ai.BridgeExposureMode
import app.rynpace.github.data.ai.BridgeHandlerCheckState
import app.rynpace.github.data.ai.BridgeHttpResponse
import app.rynpace.github.data.ai.BridgeIncomingRequest
import app.rynpace.github.data.ai.BridgeListenerState
import app.rynpace.github.data.ai.BridgeOverallReadiness
import app.rynpace.github.data.ai.CoreMetricCloudTunnelClient
import app.rynpace.github.data.ai.ExternalMcpClient
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.TunnelConnectionStatus
import app.rynpace.github.data.ai.UnifiedAiProviderClient
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.HabitEntity
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.platform.HealthConnectAvailability
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.platform.ReminderOccurrenceReconciler
import app.rynpace.github.data.platform.ReminderTapDestination
import app.rynpace.github.data.platform.ReminderTapPayload
import app.rynpace.github.data.platform.SafeHealthConnectPermissionContract
import app.rynpace.github.data.platform.StepSensorManager
import app.rynpace.github.data.preferences.CustomReminderCodec
import app.rynpace.github.data.preferences.CustomTimedReminder
import app.rynpace.github.data.preferences.ReminderCategory
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.ai.AiCoachViewModel
import app.rynpace.github.ui.reminders.ReminderTapRouter
import app.rynpace.github.ui.wellness.HabitWithStatus
import app.rynpace.github.ui.wellness.HealthConnectFeedback
import app.rynpace.github.ui.wellness.HealthConnectFeedbackTone
import app.rynpace.github.ui.wellness.WellnessViewModel
import app.rynpace.github.ui.workout.ExerciseGuideCatalog
import app.rynpace.github.ui.workout.ExerciseMotionPattern
import app.rynpace.github.ui.workout.MuscleZone
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Comprehensive unit, contract, and Robolectric regression tests covering Batch 5 P1 issues:
 * #94, #96, #119, #121, #122, #123, #124, #127, #130, #137.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoreMetricP1Batch5RegressionTest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repository: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CoreMetricRepository(db, FakeOpenFoodFactsApi())
        prefsRepo = UserPreferencesRepository(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    // -------------------------------------------------------------------------
    // #94 — Android 10 and newer use the platform backup provider.
    // -------------------------------------------------------------------------

    @Test
    fun issue94_encryptedBackupsPreserveNonAsciiPassphrases(): Unit = runBlocking {
        val passphrase = "Café-データ-2026"
        val rawPayload = """{"schemaVersion":6,"foods":[{"name":"Oats","calories":320}]}"""
        val encrypted = BackupRestoreManager.encryptBackupJson(rawPayload, passphrase)
        assertTrue(BackupRestoreManager.isEncryptedBackupJson(encrypted))
        assertEquals(rawPayload, BackupRestoreManager.decryptBackupJson(encrypted, passphrase))
    }

    @Test
    fun issue94_missingProviderAndPermissionHandlerKeepManualTrackingAvailable() = runBlocking {
        val invoked = AtomicBoolean(false)
        val contract = SafeHealthConnectPermissionContract {
            invoked.set(true)
            error("No permission handler installed")
        }
        assertFalse(contract.canResolvePermissionActivity(context, emptySet()))
        assertFalse(invoked.get())
        assertFalse(contract.canResolvePermissionActivity(context, setOf("perm.READ_STEPS")))
        assertTrue(invoked.get())
        assertTrue(contract.parseResult(0, null).isEmpty())

        val health = HealthConnectManager(context, availabilityOverride = HealthConnectAvailability.UNAVAILABLE)
        assertEquals(HealthConnectAvailability.UNAVAILABLE, health.checkAvailability())
        assertTrue(health.requiredPermissions.isNotEmpty())
        assertTrue(health.getGrantedPermissions().isEmpty())
        assertFalse(health.hasAllPermissions())
        assertTrue(health.readTodaySnapshot().isFailure)
        assertTrue(health.writeWeightKg(75.0).isFailure)
        assertTrue(health.writeStepsSample(5000).isFailure)
    }

    // -------------------------------------------------------------------------
    // #127 — Unavailable Health Connect & actionable sync results in Settings
    // -------------------------------------------------------------------------

    @Test
    fun issue127_wellnessViewModel_reportsActionableFeedbackAcrossAvailabilityAndPermissionStates() = runBlocking {
        val stepSensor = StepSensorManager(context)

        // Room opens and binds the combined UI flow asynchronously, especially on a cold build.
        suspend fun awaitState(ready: () -> Boolean) {
            kotlinx.coroutines.withTimeout(15_000) {
                while (!ready()) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    delay(10)
                }
            }
        }

        // 1) Provider unavailable
        val unavailableHc = HealthConnectManager(
            context = context,
            availabilityOverride = HealthConnectAvailability.UNAVAILABLE
        )
        val vmUnavailable = WellnessViewModel(repository, stepSensor, unavailableHc, prefsRepo)
        val jobUnavailable = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            vmUnavailable.uiState.collect {}
        }
        try {
            vmUnavailable.refreshHealthConnectStatus()
            awaitState { vmUnavailable.uiState.value.healthConnectAvailability == HealthConnectAvailability.UNAVAILABLE }
            assertEquals(HealthConnectAvailability.UNAVAILABLE, vmUnavailable.uiState.value.healthConnectAvailability)
            assertFalse(vmUnavailable.uiState.value.healthConnectPermissionsGranted)

            vmUnavailable.syncFromHealthConnect()
            awaitState { vmUnavailable.uiState.value.healthConnectFeedback != null }
            val syncUnavailableFb = vmUnavailable.uiState.value.healthConnectFeedback
            assertNotNull(syncUnavailableFb)
            assertEquals(HealthConnectFeedbackTone.WARNING, syncUnavailableFb!!.tone)
            assertTrue(
                "${syncUnavailableFb.title.resolve(context.resources)} ${syncUnavailableFb.detail.resolve(context.resources)}".contains("not available", ignoreCase = true) ||
                    "${syncUnavailableFb.title.resolve(context.resources)} ${syncUnavailableFb.detail.resolve(context.resources)}".contains("unavailable", ignoreCase = true)
            )

            vmUnavailable.pushTodayToHealthConnect()
            awaitState { vmUnavailable.uiState.value.healthConnectFeedback != syncUnavailableFb }
            val pushUnavailableFb = vmUnavailable.uiState.value.healthConnectFeedback
            assertNotNull(pushUnavailableFb)
            assertEquals(HealthConnectFeedbackTone.WARNING, pushUnavailableFb!!.tone)
        } finally {
            jobUnavailable.cancel()
        }

        // 2) Provider update required
        val updateHc = HealthConnectManager(
            context = context,
            availabilityOverride = HealthConnectAvailability.UPDATE_REQUIRED
        )
        val vmUpdate = WellnessViewModel(repository, stepSensor, updateHc, prefsRepo)
        val jobUpdate = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            vmUpdate.uiState.collect {}
        }
        try {
            vmUpdate.refreshHealthConnectStatus()
            awaitState { vmUpdate.uiState.value.healthConnectAvailability == HealthConnectAvailability.UPDATE_REQUIRED }
            assertEquals(HealthConnectAvailability.UPDATE_REQUIRED, vmUpdate.uiState.value.healthConnectAvailability)
            vmUpdate.syncFromHealthConnect()
            awaitState { vmUpdate.uiState.value.healthConnectFeedback != null }
            val updateFb = vmUpdate.uiState.value.healthConnectFeedback!!
            assertTrue("${updateFb.title.resolve(context.resources)} ${updateFb.detail.resolve(context.resources)}".contains("update", ignoreCase = true))
        } finally {
            jobUpdate.cancel()
        }

        // 3) Partial permission grant, live revocation check & denial feedback
        val availableHc = HealthConnectManager(
            context = context,
            availabilityOverride = HealthConnectAvailability.AVAILABLE
        )
        val vmAvail = WellnessViewModel(repository, stepSensor, availableHc, prefsRepo)
        val observedFeedbacks = mutableListOf<HealthConnectFeedback>()
        val jobAvail = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            vmAvail.uiState.collect { st ->
                st.healthConnectFeedback?.let { fb ->
                    if (observedFeedbacks.lastOrNull() != fb) observedFeedbacks.add(fb)
                }
            }
        }
        val observedStatuses = mutableListOf<String>()
        val jobStatus = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            vmAvail.statusMessage.collect { msg ->
                val message = msg?.resolve(context.resources)
                if (!message.isNullOrBlank()) observedStatuses.add(message)
            }
        }
        try {
            awaitState { vmAvail.uiState.value.healthConnectAvailability == HealthConnectAvailability.AVAILABLE }
            val subset = availableHc.requiredPermissions.take(2).toSet()
            vmAvail.onHealthConnectPermissionsResult(subset)
            // Partial grant feedback is emitted synchronously before live OS grant verification runs
            assertTrue(
                "Expected partial Health Connect grant status, saw: $observedStatuses",
                observedStatuses.any { it.contains("Granted 2 of", ignoreCase = true) }
            )
            awaitState { vmAvail.uiState.value.healthConnectFeedback?.tone == HealthConnectFeedbackTone.WARNING && vmAvail.uiState.value.healthConnectGrantedCount == 0 }
            // Live sync detects zero active OS grants (revoked / unavailable binder) and warns clearly
            val postSyncFb = vmAvail.uiState.value.healthConnectFeedback!!
            assertEquals(HealthConnectFeedbackTone.WARNING, postSyncFb.tone)
            assertTrue(
                "${postSyncFb.title.resolve(context.resources)} ${postSyncFb.detail.resolve(context.resources)}".contains("permission", ignoreCase = true)
            )

            // Full denial
            vmAvail.onHealthConnectPermissionsResult(emptySet())
            awaitState { vmAvail.uiState.value.healthConnectFeedback?.title?.resolve(context.resources) == "Permissions not granted" }
            assertEquals(0, vmAvail.uiState.value.healthConnectGrantedCount)
            assertEquals(HealthConnectFeedbackTone.WARNING, vmAvail.uiState.value.healthConnectFeedback?.tone)
            val deniedFb = vmAvail.uiState.value.healthConnectFeedback!!
            assertTrue(
                "${deniedFb.title.resolve(context.resources)} ${deniedFb.detail.resolve(context.resources)}".contains("not granted", ignoreCase = true) ||
                    "${deniedFb.title.resolve(context.resources)} ${deniedFb.detail.resolve(context.resources)}".contains("denied", ignoreCase = true)
            )
        } finally {
            jobStatus.cancel()
            jobAvail.cancel()
        }

        // Rationale actions recognized
        assertTrue(ReminderTapRouter.isHealthConnectRationaleAction("androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"))
        assertTrue(ReminderTapRouter.isHealthConnectRationaleAction("android.intent.action.VIEW_PERMISSION_USAGE"))
        assertFalse(ReminderTapRouter.isHealthConnectRationaleAction(Intent.ACTION_MAIN))
    }

    // -------------------------------------------------------------------------
    // #130 — Distinct reminder identities & cross-midnight reconciliation
    // -------------------------------------------------------------------------

    @Test
    fun issue130_collidingHashIds_receiveDistinctSlotIdsRequestCodesNotificationIdsAndUris() {
        // Classic Java hashCode collision: "FB".hashCode() == "Ea".hashCode() == 2236
        assertEquals("FB".hashCode(), "Ea".hashCode())

        val r1 = CustomTimedReminder(
            id = "FB",
            category = ReminderCategory.SUPPLEMENT,
            title = "Creatine",
            hour = 8,
            minute = 0
        )
        val r2 = CustomTimedReminder(
            id = "Ea",
            category = ReminderCategory.FOOD,
            title = "Lunch",
            hour = 13,
            minute = 0
        )

        val ensured = CustomReminderCodec.ensureUniqueSlotIds(listOf(r1, r2))
        assertEquals(2, ensured.size)
        val c1 = ensured[0]
        val c2 = ensured[1]

        assertTrue(c1.slotId > 0)
        assertTrue(c2.slotId > 0)
        assertNotEquals("Colliding IDs must have distinct persisted slotIds", c1.slotId, c2.slotId)
        assertNotEquals("Alarm request codes must not collide", c1.alarmRequestCode, c2.alarmRequestCode)
        assertNotEquals("Notification IDs must not collide", c1.notificationId, c2.notificationId)

        // Serialization round-trip preserves distinct slotIds
        val decoded = CustomReminderCodec.decode(CustomReminderCodec.encode(ensured))
        assertEquals(c1.slotId, decoded[0].slotId)
        assertEquals(c2.slotId, decoded[1].slotId)

        // Tap launch intents also carry distinct data URIs so extras never clobber
        val i1 = NotificationHelper.buildReminderTapLaunchIntent(
            context,
            ReminderTapPayload(ReminderTapDestination.CUSTOM_SUPPLEMENT, c1.id, c1.title, c1.note)
        )
        val i2 = NotificationHelper.buildReminderTapLaunchIntent(
            context,
            ReminderTapPayload(ReminderTapDestination.CUSTOM_FOOD, c2.id, c2.title, c2.note)
        )
        assertNotEquals(i1.data, i2.data)
    }

    @Test
    fun issue130_delayedAlarmAcrossMidnight_evaluatesIntendedDayDeduplicatesAndReschedulesNextWeek() {
        val tz = TimeZone.getTimeZone("America/New_York")
        // Monday 2026-06-08 23:59 reminder delivered late at Tuesday 2026-06-09 00:02
        val tuesdayAfterMidnight = Calendar.getInstance(tz).apply {
            set(2026, Calendar.JUNE, 9, 0, 2, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val mondayOnlyIsoDays = setOf(1) // ISO Monday = 1

        val firstDelivery = ReminderOccurrenceReconciler.reconcileDelivery(
            scheduledHour = 23,
            scheduledMinute = 59,
            allowedIsoDays = mondayOnlyIsoDays,
            receivedAtEpochMs = tuesdayAfterMidnight,
            lastDeliveredDateKey = null,
            timeZone = tz
        )
        assertTrue("23:59 Mon alarm arriving at 00:02 Tue must still fire for Monday", firstDelivery.shouldDeliver)
        assertEquals("2026-06-08", firstDelivery.intendedDateKey)

        // Next scheduled occurrence must be next Monday (2026-06-15 23:59), NOT repeated today
        val nextCal = Calendar.getInstance(tz).apply { timeInMillis = firstDelivery.nextTriggerEpochMs }
        assertEquals(2026, nextCal.get(Calendar.YEAR))
        assertEquals(Calendar.JUNE, nextCal.get(Calendar.MONTH))
        assertEquals(15, nextCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(23, nextCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(59, nextCal.get(Calendar.MINUTE))

        // Duplicate delivery or reopen/reschedule for the same Monday date key must NOT fire twice
        val duplicateDelivery = ReminderOccurrenceReconciler.reconcileDelivery(
            scheduledHour = 23,
            scheduledMinute = 59,
            allowedIsoDays = mondayOnlyIsoDays,
            receivedAtEpochMs = tuesdayAfterMidnight + 60_000L,
            lastDeliveredDateKey = firstDelivery.intendedDateKey,
            timeZone = tz
        )
        assertFalse("Duplicate delivery for same occurrence must be deduplicated", duplicateDelivery.shouldDeliver)
        assertEquals("already_delivered", duplicateDelivery.reason)

        // Alarm arriving outside the late grace window on Tuesday (e.g., 05:00 Tue) for Monday-only does NOT fire
        val tuesdayMorning = Calendar.getInstance(tz).apply {
            set(2026, Calendar.JUNE, 9, 5, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tooLate = ReminderOccurrenceReconciler.reconcileDelivery(
            scheduledHour = 23,
            scheduledMinute = 59,
            allowedIsoDays = mondayOnlyIsoDays,
            receivedAtEpochMs = tuesdayMorning,
            lastDeliveredDateKey = null,
            timeZone = tz
        )
        assertFalse("Alarm outside late grace window on wrong weekday must not fire", tooLate.shouldDeliver)
    }

    // -------------------------------------------------------------------------
    // #137 — Reminder tap routing & single-consumption intent safety
    // -------------------------------------------------------------------------

    @Test
    fun issue137_reminderTapIntent_consumesOnceAndRoutesActiveAndDeletedRemindersSafely() {
        val supplementPayload = ReminderTapPayload(
            destination = ReminderTapDestination.CUSTOM_SUPPLEMENT,
            reminderId = "supp-creatine",
            title = "Creatine 5g",
            note = "Take with water"
        )
        val launchIntent = NotificationHelper.buildReminderTapLaunchIntent(context, supplementPayload)

        val firstRead = NotificationHelper.extractReminderTapPayload(launchIntent, consumeExtras = true)
        assertNotNull(firstRead)
        assertEquals(ReminderTapDestination.CUSTOM_SUPPLEMENT, firstRead!!.destination)
        assertEquals("supp-creatine", firstRead.reminderId)
        assertEquals("Creatine 5g", firstRead.title)

        // Second read (simulating configuration change / recreation) must return null (no replay!)
        val secondRead = NotificationHelper.extractReminderTapPayload(launchIntent, consumeExtras = true)
        assertNull("Reminder tap payload must be consumed once and never replayed", secondRead)

        val existingHabit = HabitWithStatus(
            habit = HabitEntity(id = 42L, name = "Creatine 5g", category = "Supplement", targetLabel = "Daily"),
            completedToday = false,
            streakDays = 4
        )
        val activeReminder = CustomTimedReminder(
            id = "supp-creatine",
            category = ReminderCategory.SUPPLEMENT,
            title = "Creatine 5g",
            hour = 8,
            minute = 0
        )

        // Active supplement reminder routes to Today, matches habit, shows confirmation dialog (never auto-completes)
        val activeRoute = ReminderTapRouter.resolve(
            payload = firstRead,
            customReminders = listOf(activeReminder),
            habits = listOf(existingHabit)
        )
        assertEquals(CoreMetricTab.TODAY, activeRoute.targetTab)
        assertTrue(activeRoute.showConfirmationDialog)
        assertFalse(activeRoute.reminderWasDeleted)
        assertEquals(42L, activeRoute.matchedHabit?.habit?.id)

        // Deleted supplement reminder falls back cleanly without crashing
        val deletedRoute = ReminderTapRouter.resolve(
            payload = firstRead,
            customReminders = emptyList(),
            habits = listOf(existingHabit)
        )
        assertEquals(CoreMetricTab.TODAY, deletedRoute.targetTab)
        assertTrue(deletedRoute.reminderWasDeleted)
        assertTrue(deletedRoute.bannerMessage.contains("removed", ignoreCase = true))

        // Food reminder routes to Fuel with confirmation dialog
        val foodRoute = ReminderTapRouter.resolve(
            payload = ReminderTapPayload(ReminderTapDestination.CUSTOM_FOOD, "food-1", "Post-Workout Shake"),
            customReminders = listOf(
                CustomTimedReminder(id = "food-1", category = ReminderCategory.FOOD, title = "Post-Workout Shake", hour = 17, minute = 0)
            ),
            habits = emptyList()
        )
        assertEquals(CoreMetricTab.FUEL, foodRoute.targetTab)
        assertTrue(foodRoute.showConfirmationDialog)
        assertFalse(foodRoute.reminderWasDeleted)

        // #137 follow-up: "Take Vitamin D3" must select "Vitamin D3" (ID 2) over shorter "Vitamin D" (ID 1) in BOTH list orders
        val vitD = HabitWithStatus(
            habit = HabitEntity(id = 1L, name = "Vitamin D", category = "Supplement", targetLabel = "Daily"),
            completedToday = false,
            streakDays = 1
        )
        val vitD3 = HabitWithStatus(
            habit = HabitEntity(id = 2L, name = "Vitamin D3", category = "Supplement", targetLabel = "Daily"),
            completedToday = false,
            streakDays = 3
        )
        val d3Reminder = CustomTimedReminder(
            id = "d3",
            category = ReminderCategory.SUPPLEMENT,
            title = "Take Vitamin D3",
            hour = 7,
            minute = 0
        )
        val d3Payload = ReminderTapPayload(
            destination = ReminderTapDestination.CUSTOM_SUPPLEMENT,
            reminderId = "d3",
            title = "Take Vitamin D3"
        )
        val forwardRoute = ReminderTapRouter.resolve(d3Payload, listOf(d3Reminder), listOf(vitD, vitD3))
        assertEquals("Forward order must select Vitamin D3 (ID 2)", 2L, forwardRoute.matchedHabit?.habit?.id)
        assertFalse(forwardRoute.isAmbiguousHabitMatch)

        val reversedRoute = ReminderTapRouter.resolve(d3Payload, listOf(d3Reminder), listOf(vitD3, vitD))
        assertEquals("Reversed order must select Vitamin D3 (ID 2)", 2L, reversedRoute.matchedHabit?.habit?.id)
        assertFalse(reversedRoute.isAmbiguousHabitMatch)

        // Duplicate titles remain ambiguous so user explicitly chooses instead of guessing
        val dupA = HabitWithStatus(HabitEntity(id = 10L, name = "Vitamin D3", category = "Supplement", targetLabel = "AM"), false, 0)
        val dupB = HabitWithStatus(HabitEntity(id = 11L, name = "Vitamin D3", category = "Supplement", targetLabel = "PM"), false, 0)
        val dupRoute = ReminderTapRouter.resolve(d3Payload, listOf(d3Reminder), listOf(dupA, dupB))
        assertNull("Duplicate habit titles must not auto-pick one silently", dupRoute.matchedHabit)
        assertTrue(dupRoute.isAmbiguousHabitMatch)
        assertEquals(listOf(10L, 11L), dupRoute.candidateHabits.map { it.habit.id })

        // Stable linkedHabitId resolves directly; if linked target was deleted, never hijack another habit
        val linkedReminder = d3Reminder.copy(linkedHabitId = 1L)
        val linkedRoute = ReminderTapRouter.resolve(d3Payload, listOf(linkedReminder), listOf(vitD, vitD3))
        assertEquals(1L, linkedRoute.matchedHabit?.habit?.id)

        val deletedLinkedReminder = d3Reminder.copy(linkedHabitId = 999L)
        val deletedLinkedRoute = ReminderTapRouter.resolve(d3Payload, listOf(deletedLinkedReminder), listOf(vitD, vitD3))
        assertNull("Deleted linked habit must not silently match another habit", deletedLinkedRoute.matchedHabit)
        assertTrue(deletedLinkedRoute.linkedHabitMissing)

        // No match
        val noMatchRoute = ReminderTapRouter.resolve(
            ReminderTapPayload(ReminderTapDestination.CUSTOM_SUPPLEMENT, "z1", "Take Zinc 15mg"),
            listOf(CustomTimedReminder(id = "z1", category = ReminderCategory.SUPPLEMENT, title = "Take Zinc 15mg", hour = 9, minute = 0)),
            listOf(vitD, vitD3)
        )
        assertNull(noMatchRoute.matchedHabit)
        assertTrue(noMatchRoute.candidateHabits.isEmpty())
    }

    // -------------------------------------------------------------------------
    // #119 — Exercise guide fallbacks & removal of invented activation %
    // -------------------------------------------------------------------------

    @Test
    fun issue119_exerciseGuideCatalog_usesAccuratePatternsAndExplicitUnavailableFallback() {
        // Face Pull must NOT map to a generic horizontal row; it uses FACE_PULL with SHOULDERS + UPPER_BACK
        val facePull = ExerciseGuideCatalog.resolve("Face Pull", "Shoulders")
        assertTrue(facePull.hasVerifiedVisualGuide)
        assertEquals(ExerciseMotionPattern.FACE_PULL, facePull.motionPattern)
        assertTrue(facePull.primaryZones.contains(MuscleZone.SHOULDERS))
        assertTrue(facePull.primaryZones.contains(MuscleZone.UPPER_BACK))

        // Overhead Tricep Extension must map to OVERHEAD_TRICEP_EXTENSION with TRICEPS (never BICEPS)
        val overheadTricep = ExerciseGuideCatalog.resolve("Overhead Tricep Extension", "Arms")
        assertTrue(overheadTricep.hasVerifiedVisualGuide)
        assertEquals(ExerciseMotionPattern.OVERHEAD_TRICEP_EXTENSION, overheadTricep.motionPattern)
        assertEquals(listOf(MuscleZone.TRICEPS), overheadTricep.primaryZones)
        assertFalse(overheadTricep.primaryZones.contains(MuscleZone.BICEPS))

        // Generic "Arms" extension name must also map to tricep extension, never biceps curl
        val armExtension = ExerciseGuideCatalog.resolve("Single-Arm Overhead Extension", "Arms")
        assertEquals(ExerciseMotionPattern.OVERHEAD_TRICEP_EXTENSION, armExtension.motionPattern)
        assertTrue(armExtension.primaryZones.contains(MuscleZone.TRICEPS))
        assertFalse(armExtension.primaryZones.contains(MuscleZone.BICEPS))

        // Unmapped / custom movement MUST return explicit unavailable guide — never silent CORE/ABS fallback
        val customFullBody = ExerciseGuideCatalog.resolve("Custom Full-Body Mobility Complex", "Full Body")
        assertFalse("Unmatched custom movement must not pretend to have a verified 3D guide", customFullBody.hasVerifiedVisualGuide)
        assertNull(customFullBody.motionPattern)
        assertTrue(customFullBody.primaryZones.isEmpty())
        assertTrue(customFullBody.secondaryZones.isEmpty())
        assertTrue(customFullBody.formSteps.isEmpty())
        assertFalse(customFullBody.unavailabilityReason.isNullOrBlank())

        // #119 follow-up: lower-body movements with "curl" or "kickback" must NEVER receive arm instructions
        val hamstringCurl = ExerciseGuideCatalog.resolve("Single Leg Hamstring Curl", "Legs")
        assertFalse("Single Leg Hamstring Curl must not resolve to an arm curl guide", hamstringCurl.hasVerifiedVisualGuide)
        assertNull(hamstringCurl.motionPattern)
        assertFalse(hamstringCurl.primaryZones.contains(MuscleZone.BICEPS))
        assertTrue(hamstringCurl.primaryZones.isEmpty())
        assertTrue(hamstringCurl.formSteps.isEmpty())
        assertFalse(hamstringCurl.unavailabilityReason.isNullOrBlank())

        val gluteKickback = ExerciseGuideCatalog.resolve("Cable Glute Kickback", "Glutes")
        assertFalse("Cable Glute Kickback must not resolve to a triceps pushdown guide", gluteKickback.hasVerifiedVisualGuide)
        assertNull(gluteKickback.motionPattern)
        assertFalse(gluteKickback.primaryZones.contains(MuscleZone.TRICEPS))
        assertTrue(gluteKickback.primaryZones.isEmpty())
        assertTrue(gluteKickback.formSteps.isEmpty())
        assertFalse(gluteKickback.unavailabilityReason.isNullOrBlank())

        // Positive arm controls remain verified and anatomically accurate
        val bicepsCurl = ExerciseGuideCatalog.resolve("Barbell Bicep Curl", "Arms")
        assertTrue(bicepsCurl.hasVerifiedVisualGuide)
        assertEquals(ExerciseMotionPattern.CURL, bicepsCurl.motionPattern)
        assertEquals(listOf(MuscleZone.BICEPS), bicepsCurl.primaryZones)
        assertTrue(bicepsCurl.formSteps.isNotEmpty())

        val tricepKickback = ExerciseGuideCatalog.resolve("Dumbbell Tricep Kickback", "Arms")
        assertTrue(tricepKickback.hasVerifiedVisualGuide)
        assertEquals(ExerciseMotionPattern.PUSHDOWN, tricepKickback.motionPattern)
        assertEquals(listOf(MuscleZone.TRICEPS), tricepKickback.primaryZones)
        assertTrue(tricepKickback.formSteps.isNotEmpty())
    }

    // -------------------------------------------------------------------------
    // #121 — Reference relay registration & HTTP 204/205/304 null-body handling
    // -------------------------------------------------------------------------

    @Test
    fun issue121_cloudTunnelClient_registrationHandshakeTimeoutDeduplicationAndNoContentResponses() = runBlocking {
        val sentFrames = CopyOnWriteArrayList<String>()
        val audits = CopyOnWriteArrayList<String>()
        val createdListeners = CopyOnWriteArrayList<WebSocketListener>()
        val fakeSockets = CopyOnWriteArrayList<FakeWebSocket>()

        val tunnel = CoreMetricCloudTunnelClient(
            requestDispatcher = { req ->
                when {
                    req.method == "OPTIONS" -> BridgeHttpResponse(204, "No Content", "")
                    req.method == "DELETE" && req.path == "/mcp" -> BridgeHttpResponse(204, "No Content", "", headers = mapOf("Content-Type" to "application/json", "X-Session" to "closed"))
                    req.path == "/api/v1/not-modified" -> BridgeHttpResponse(304, "Not Modified", "")
                    req.path == "/api/v1/reset" -> BridgeHttpResponse(205, "Reset Content", "")
                    else -> BridgeHttpResponse(200, "OK", """{"ok":true}""")
                }
            },
            onAudit = { _, action, outcome -> audits.add("$action::$outcome") },
            registrationTimeoutMs = 1_000L,
            webSocketFactory = { req, listener ->
                val ws = FakeWebSocket(req, sentFrames)
                fakeSockets.add(ws)
                createdListeners.add(listener)
                ws
            }
        )

        val config = LocalBridgeConfig(
            enabled = true,
            bearerToken = "secret-token-xyz",
            exposureMode = BridgeExposureMode.CLOUD_DOMAIN,
            usernameHandle = "frank",
            baseDomain = "coremetric.io",
            relayGatewayUrl = "wss://relay.coremetric.io/v1/tunnel/connect"
        )

        try {
            // 1) Missing tunnel_registered ack hits bounded timeout -> actionable ERROR state (not stuck CONNECTING forever)
            tunnel.connect(config)
            val ws1 = fakeSockets.last()
            val l1 = createdListeners.last()
            l1.onOpen(ws1, fakeUpgradeResponse(ws1.request()))
            assertEquals(TunnelConnectionStatus.CONNECTING, tunnel.state.value.status)
            assertTrue("Client must send tunnel_register frame on open", sentFrames.any { it.contains("\"tunnel_register\"") })

            kotlinx.coroutines.withTimeout(10_000L) {
                tunnel.state.first { it.status != TunnelConnectionStatus.CONNECTING }
            }
            assertEquals(
                "Missing tunnel_registered ack must transition to actionable ERROR after timeout",
                TunnelConnectionStatus.ERROR,
                tunnel.state.value.status
            )
            assertTrue(tunnel.state.value.detail.contains("tunnel_registered", ignoreCase = true))

            // 2) Reconnect + valid tunnel_registered ack transitions to CONNECTED once (duplicate ack ignored)
            sentFrames.clear()
            audits.clear()
            tunnel.connect(config)
            val ws2 = fakeSockets.last()
            val l2 = createdListeners.last()
            l2.onOpen(ws2, fakeUpgradeResponse(ws2.request()))
            l1.onMessage(ws1, """{"type":"tunnel_registered"}""")
            assertEquals("A late ACK from a timed out socket cannot register the next socket",
                TunnelConnectionStatus.CONNECTING, tunnel.state.value.status)
            assertTrue(audits.none { it.startsWith("WSS registered") })
            l2.onMessage(ws2, """{"type":"tunnel_registered","protocol":"coremetric-tunnel-v1","subdomain":"frank","domain":"frank.coremetric.io"}""")
            l2.onMessage(ws2, """{"type":"tunnel_registered","protocol":"coremetric-tunnel-v1","subdomain":"frank","domain":"frank.coremetric.io"}""")
            // Registration must have completed by the time the socket callback returns.

            assertEquals(TunnelConnectionStatus.CONNECTED, tunnel.state.value.status)
            assertEquals(
                "Duplicate tunnel_registered ack must only register/audit once",
                1,
                audits.count { it.startsWith("WSS registered") }
            )

            // 3) 204 / 205 / 304 responses must omit body & Content-Type while preserving statusCode
            for ((reqId, method, path, expectedCode) in listOf(
                listOf("r-204", "DELETE", "/mcp", "204"),
                listOf("r-205", "POST", "/api/v1/reset", "205"),
                listOf("r-304", "GET", "/api/v1/not-modified", "304")
            )) {
                sentFrames.clear()
                l2.onMessage(
                    ws2,
                    JSONObject()
                        .put("type", "http_request")
                        .put("requestId", reqId)
                        .put("method", method)
                        .put("path", path)
                        .put("headers", JSONObject())
                        .put("body", "")
                        .toString()
                )
                val reply = kotlinx.coroutines.withTimeout(10_000L) {
                    while (sentFrames.isEmpty()) delay(10L)
                    JSONObject(sentFrames.single())
                }
                assertEquals("http_response", reply.getString("type"))
                assertEquals(reqId, reply.getString("requestId"))
                assertEquals(expectedCode.toInt(), reply.getInt("statusCode"))
                assertFalse("Null-body HTTP $expectedCode must omit body field", reply.has("body"))
                assertFalse("Null-body HTTP $expectedCode must omit contentType field", reply.has("contentType"))
                val hdrs = reply.optJSONObject("headers")
                if (hdrs != null) {
                    assertFalse("Null-body HTTP $expectedCode must strip Content-Type header", hdrs.has("Content-Type"))
                    assertFalse("Null-body HTTP $expectedCode must strip Content-Length header", hdrs.has("Content-Length"))
                }
            }

            // 4) Reference Cloudflare Worker script handles tunnel_register -> tunnel_registered AND null-body 204/205/304
            val workerScript = CoreMetricCloudTunnelClient.buildStatelessEdgeWorkerReferenceScript("coremetric.io")
            assertTrue(workerScript.contains("msg.type === \"tunnel_register\""))
            assertTrue(workerScript.contains("type: \"tunnel_registered\""))
            assertTrue(workerScript.contains("status === 204 || status === 205 || status === 304"))
            assertTrue(workerScript.contains("new Response(null, { status, headers: respHeaders })"))
        } finally {
            tunnel.shutdown()
        }
    }

    // -------------------------------------------------------------------------
    // #122 — OpenAPI 3.0.3 structural & live route contract validation
    // -------------------------------------------------------------------------

    @Test
    fun issue122_exportedOpenApiSpec_isValid303AndMatchesEveryImplementedConnectorRoute() = runBlocking {
        val coordinator = AgentApprovalCoordinator(repository, prefsRepo)
        val bridge = LocalMcpRestBridgeServer(repository, coordinator)
        val token = "openapi-contract-token-999"
        try {
            bridge.applyConfig(
                LocalBridgeConfig(
                    enabled = false,
                    bearerToken = token,
                    exposureMode = BridgeExposureMode.CLOUD_DOMAIN,
                    usernameHandle = "frank",
                    baseDomain = "coremetric.io"
                )
            )
            val specResp = bridge.dispatchHttpRequest(
                BridgeIncomingRequest(
                    method = "GET",
                    path = "/api/v1/openapi.json",
                    headers = mapOf(
                        "host" to "frank.coremetric.io",
                        "authorization" to "Bearer $token"
                    ),
                    body = ""
                )
            )
            assertEquals(200, specResp.statusCode)
            val spec = JSONObject(specResp.body)

            // Structural OpenAPI 3.0.3 checks
            assertEquals("3.0.3", spec.getString("openapi"))
            assertTrue(spec.getJSONObject("info").getString("title").isNotBlank())
            assertTrue(spec.getJSONArray("servers").length() >= 1)
            val bearerScheme = spec.getJSONObject("components")
                .getJSONObject("securitySchemes")
                .getJSONObject("bearerAuth")
            assertEquals("http", bearerScheme.getString("type"))
            assertEquals("bearer", bearerScheme.getString("scheme"))

            val paths = spec.getJSONObject("paths")
            assertTrue("Spec must document paths", paths.length() >= 12)

            val seenOperationIds = mutableSetOf<String>()
            val pathKeys = paths.keys()
            while (pathKeys.hasNext()) {
                val pathTemplate = pathKeys.next()
                val pathItem = paths.getJSONObject(pathTemplate)
                val methods = pathItem.keys()
                while (methods.hasNext()) {
                    val method = methods.next().uppercase()
                    val op = pathItem.getJSONObject(method.lowercase())

                    val opId = op.optString("operationId")
                    assertTrue("Every operation must define operationId ($method $pathTemplate)", opId.isNotBlank())
                    assertTrue("Duplicate operationId: $opId", seenOperationIds.add(opId))

                    val responses = op.optJSONObject("responses")
                    assertNotNull("OpenAPI 3.0.3 requires responses on $method $pathTemplate", responses)
                    assertTrue("responses must not be empty on $method $pathTemplate", responses!!.length() > 0)

                    // Exercise EVERY documented (method, path) against the real dispatcher!
                    val concretePath = when (pathTemplate) {
                        "/api/v1/approvals/{approvalId}" -> "/api/v1/approvals/nonexistent-id"
                        "/api/v1/nutrition" -> "/api/v1/nutrition?date=2026-06-08"
                        "/api/v1/workouts" -> "/api/v1/workouts?limit=5"
                        else -> pathTemplate
                    }
                    val reqBody = when {
                        method == "POST" && pathTemplate == "/mcp" ->
                            """{"jsonrpc":"2.0","id":"1","method":"ping","params":{}}"""
                        method == "POST" && pathTemplate == "/api/v1/logs/food" ->
                            """{"name":"Greek Yogurt","calories":140,"proteinG":15}"""
                        method == "POST" && pathTemplate == "/api/v1/logs/water" ->
                            """{"amountMl":350}"""
                        method == "POST" && pathTemplate == "/api/v1/logs/workout" ->
                            """{"title":"Push","sets":[{"exerciseName":"Bench Press","reps":8,"weightKg":80}]}"""
                        method == "POST" && pathTemplate == "/api/v1/logs/weight" ->
                            """{"weightKg":76.5}"""
                        else -> ""
                    }
                    val dispatched = bridge.dispatchHttpRequest(
                        BridgeIncomingRequest(
                            method = method,
                            path = concretePath,
                            headers = mapOf(
                                "host" to "frank.coremetric.io",
                                "authorization" to "Bearer $token"
                            ),
                            body = reqBody
                        )
                    )
                    val codeStr = dispatched.statusCode.toString()
                    assertTrue(
                        "Dispatched status $codeStr for $method $pathTemplate must be documented in OpenAPI responses (${responses.keys().asSequence().toList()})",
                        responses.has(codeStr)
                    )

                    // Verify undocumented-auth behavior matches security declaration
                    val isPublic = op.optJSONArray("security")?.length() == 0
                    val unauthResp = bridge.dispatchHttpRequest(
                        BridgeIncomingRequest(
                            method = method,
                            path = concretePath,
                            headers = mapOf("host" to "frank.coremetric.io"),
                            body = reqBody
                        )
                    )
                    if (isPublic) {
                        assertEquals("Public route $method $pathTemplate must allow unauthenticated access", 200, unauthResp.statusCode)
                    } else {
                        assertEquals("Protected route $method $pathTemplate must reject unauthenticated calls with 401", 401, unauthResp.statusCode)
                    }
                }
            }
        } finally {
            bridge.shutdown()
        }
    }

    // -------------------------------------------------------------------------
    // #123 — Distinguish internal bridge handler checks from service readiness
    // -------------------------------------------------------------------------

    @Test
    fun issue123_bridgeDiagnostics_distinguishStoppedBindFailedAndRunningListenerStates() = runBlocking {
        val coordinator = AgentApprovalCoordinator(repository, prefsRepo)
        val shouldFailBind = AtomicBoolean(true)
        val bridge = LocalMcpRestBridgeServer(
            repository = repository,
            approvalCoordinator = coordinator,
            serverSocketFactory = { port, addr ->
                if (shouldFailBind.get()) {
                    throw IOException("Address already in use")
                }
                ServerSocket(0, 32, addr) // Ephemeral port for deterministic clean restart
            }
        )

        val baseConfig = LocalBridgeConfig(
            enabled = false,
            bearerToken = "diag-token-777",
            exposureMode = BridgeExposureMode.LOOPBACK,
            port = 18787
        )

        try {
            // 1) STOPPED: handler check passes in-process, but readiness MUST NOT report Ready/Verified
            bridge.applyConfig(baseConfig)
            assertEquals(BridgeListenerState.STOPPED, bridge.runtimeState.value.listenerState)
            val stoppedReport = bridge.runDiagnosticCheck()
            assertEquals(BridgeListenerState.STOPPED, stoppedReport.listenerState)
            assertEquals(BridgeHandlerCheckState.PASSED, stoppedReport.handlerCheckState)
            assertEquals(BridgeOverallReadiness.HANDLERS_ONLY_NOT_SERVING, stoppedReport.overallReadiness)
            assertFalse(stoppedReport.isServingExternalRequests)
            assertFalse(stoppedReport.isReadyForConfiguredMode)
            assertFalse("Stopped bridge must never claim Verified", stoppedReport.summary.contains("Verified", ignoreCase = true))
            assertTrue(stoppedReport.summary.contains("NOT serving", ignoreCase = true))

            // 2) BIND_FAILED: socket failure transitions cleanly to BIND_FAILED with error and NOT serving
            bridge.applyConfig(baseConfig.copy(enabled = true))
            assertEquals(BridgeListenerState.BIND_FAILED, bridge.runtimeState.value.listenerState)
            assertFalse(bridge.runtimeState.value.isRunning)
            assertNotNull(bridge.runtimeState.value.lastError)
            val bindFailedReport = bridge.runDiagnosticCheck()
            assertEquals(BridgeListenerState.BIND_FAILED, bindFailedReport.listenerState)
            assertEquals(BridgeOverallReadiness.HANDLERS_ONLY_NOT_SERVING, bindFailedReport.overallReadiness)
            assertFalse(bindFailedReport.isServingExternalRequests)

            // 3) Clean restart once port is free -> RUNNING + READY_LOCAL
            shouldFailBind.set(false)
            bridge.applyConfig(baseConfig.copy(enabled = true))
            assertEquals(BridgeListenerState.RUNNING, bridge.runtimeState.value.listenerState)
            assertTrue(bridge.runtimeState.value.isRunning)
            assertNull(bridge.runtimeState.value.lastError)

            val runningReport = bridge.runDiagnosticCheck()
            assertEquals(BridgeListenerState.RUNNING, runningReport.listenerState)
            assertEquals(BridgeHandlerCheckState.PASSED, runningReport.handlerCheckState)
            assertEquals(BridgeOverallReadiness.READY_LOCAL, runningReport.overallReadiness)
            assertTrue(runningReport.isServingExternalRequests)
            assertTrue(runningReport.isReadyForConfiguredMode)
        } finally {
            bridge.shutdown()
        }
    }

    // -------------------------------------------------------------------------
    // #124 — Provider capability adaptation & chat history normalization
    // -------------------------------------------------------------------------

    @Test
    fun issue124_providerAdapter_adaptsParametersAndNormalizesTruncatedHistoryAcrossProviders() {
        // 1) OpenAI reasoning model (o3-mini / o1 / gpt-5): omits temperature, uses max_completion_tokens & developer role
        val o3Profile = AiProviderProfile(
            id = "p-o3",
            name = "OpenAI o3-mini",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "o3-mini",
            apiKey = "sk-test"
        )
        val o3Payload = AiProviderRequestAdapter.buildOpenAiPayload(
            profile = o3Profile,
            systemPrompt = "Coach system",
            messages = listOf(AiRequestMessage(AiMessageRole.USER, "Plan legs day")),
            temperature = 0.4,
            maxTokens = 1200
        )
        assertFalse("OpenAI reasoning model must omit temperature", o3Payload.has("temperature"))
        assertFalse("OpenAI reasoning model must omit max_tokens", o3Payload.has("max_tokens"))
        assertEquals(1200, o3Payload.getInt("max_completion_tokens"))
        assertEquals("developer", o3Payload.getJSONArray("messages").getJSONObject(0).getString("role"))

        // 1b) GPT-5 family variants including dotted minor and dated IDs (#124 follow-up)
        val gpt5Variants = listOf("gpt-5", "gpt-5-mini", "gpt-5.1", "gpt-5.1-2025-11-13")
        for (modelId in gpt5Variants) {
            val profile = o3Profile.copy(id = "p-$modelId", modelId = modelId)
            val payload = AiProviderRequestAdapter.buildOpenAiPayload(
                profile = profile,
                systemPrompt = "Coach",
                messages = listOf(AiRequestMessage(AiMessageRole.USER, "Hello")),
                temperature = 0.4,
                maxTokens = 256
            )
            assertTrue("$modelId must include max_completion_tokens", payload.has("max_completion_tokens"))
            assertEquals(256, payload.getInt("max_completion_tokens"))
            assertFalse("$modelId must NOT include legacy max_tokens", payload.has("max_tokens"))
            assertFalse("$modelId must omit unsupported temperature", payload.has("temperature"))
            val msgs = payload.getJSONArray("messages")
            assertEquals(2, msgs.length())
            assertEquals("developer", msgs.getJSONObject(0).getString("role"))
            assertEquals("user", msgs.getJSONObject(1).getString("role"))
            assertEquals("Hello", msgs.getJSONObject(1).getString("content"))
        }

        // 2) Standard OpenAI chat model (gpt-4o): keeps temperature & max_tokens & system role
        val gpt4oProfile = o3Profile.copy(id = "p-4o", modelId = "gpt-4o")
        val gpt4oPayload = AiProviderRequestAdapter.buildOpenAiPayload(
            profile = gpt4oProfile,
            systemPrompt = "Coach system",
            messages = listOf(AiRequestMessage(AiMessageRole.USER, "Plan legs day")),
            temperature = 0.4,
            maxTokens = 1200
        )
        assertTrue(gpt4oPayload.has("temperature"))
        assertEquals(0.4, gpt4oPayload.getDouble("temperature"), 0.0001)
        assertEquals(1200, gpt4oPayload.getInt("max_tokens"))
        assertFalse(gpt4oPayload.has("max_completion_tokens"))
        assertEquals("system", gpt4oPayload.getJSONArray("messages").getJSONObject(0).getString("role"))

        // 3) Anthropic post-truncation normalization: top-level system, starts with user, merges consecutive user turns
        val messyHistory = listOf(
            AiRequestMessage(AiMessageRole.USER, "Old Q1"),
            AiRequestMessage(AiMessageRole.ASSISTANT, "Old A1"),
            AiRequestMessage(AiMessageRole.ASSISTANT, "Leading assistant after truncation"),
            AiRequestMessage(AiMessageRole.USER, "First failed try"),
            AiRequestMessage(AiMessageRole.USER, "Second try"),
            AiRequestMessage(AiMessageRole.ASSISTANT, "Helpful reply"),
            AiRequestMessage(AiMessageRole.USER, "Follow-up")
        )
        val normalizedForClaude = AiProviderRequestAdapter.normalizeMessagesForProvider(
            providerType = AiProviderType.ANTHROPIC,
            messages = messyHistory,
            maxHistoryMessages = 5 // slices onto "Leading assistant after truncation"
        )
        assertEquals(AiMessageRole.USER, normalizedForClaude.first().role)
        assertEquals(3, normalizedForClaude.size)
        assertEquals("First failed try\n\nSecond try", normalizedForClaude[0].text)
        assertEquals(AiMessageRole.ASSISTANT, normalizedForClaude[1].role)
        assertEquals(AiMessageRole.USER, normalizedForClaude[2].role)

        val claudeProfile = AiProviderProfile(
            id = "p-claude",
            name = "Claude",
            providerType = AiProviderType.ANTHROPIC,
            baseUrl = "https://api.anthropic.com/v1",
            modelId = "claude-sonnet-4-20250514",
            apiKey = "sk-ant-test"
        )
        val claudePayload = AiProviderRequestAdapter.buildAnthropicPayload(
            profile = claudeProfile,
            systemPrompt = "Coach system",
            messages = normalizedForClaude,
            temperature = 0.3,
            maxTokens = 1000
        )
        assertEquals("Coach system", claudePayload.getString("system"))
        val claudeMsgs = claudePayload.getJSONArray("messages")
        assertEquals("user", claudeMsgs.getJSONObject(0).getString("role"))
        for (i in 1 until claudeMsgs.length()) {
            assertNotEquals(
                "Anthropic messages must strictly alternate roles",
                claudeMsgs.getJSONObject(i - 1).getString("role"),
                claudeMsgs.getJSONObject(i).getString("role")
            )
        }

        // 4) Gemini payload uses systemInstruction outside contents & alternating user/model turns
        val geminiPayload = AiProviderRequestAdapter.buildGeminiPayload(
            systemPrompt = "Gemini coach",
            messages = messyHistory.drop(2),
            temperature = 0.3,
            maxTokens = 900
        )
        assertTrue(geminiPayload.has("systemInstruction"))
        val contents = geminiPayload.getJSONArray("contents")
        assertEquals("user", contents.getJSONObject(0).getString("role"))
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        assertEquals("user", contents.getJSONObject(2).getString("role"))
    }

    @Test
    fun issue124_aiCoachViewModel_preservesHistoryAndAvoidsDuplicatesOnRetryAfterProviderError() = runBlocking {
        val callCount = AtomicInteger(0)
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val attempt = callCount.incrementAndGet()
                val req = chain.request()
                if (attempt == 1) {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(400)
                        .message("Bad Request")
                        .body("""{"error":{"message":"Temporary parameter mismatch"}}""".toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"choices":[{"message":{"content":"Recovered coach advice!"}}]}""".toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }
            .build()

        val vaultRepo = AiVaultRepository(context)
        val profile = AiProviderProfile(
            id = "retry-o3",
            name = "OpenAI o3",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "o3-mini",
            apiKey = "sk-test-123"
        )
        vaultRepo.saveProviderProfile(profile, makeActive = true)

        val providerClient = UnifiedAiProviderClient(mockHttpClient)
        val mcpClient = ExternalMcpClient()
        val coordinator = AgentApprovalCoordinator(repository, prefsRepo)
        val bridge = LocalMcpRestBridgeServer(repository, coordinator)
        val orchestrator = AiCoachOrchestrator(context, repository, providerClient, mcpClient, coordinator)
        val vm = AiCoachViewModel(vaultRepo, providerClient, mcpClient, bridge, coordinator, orchestrator)

        val collectJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            vm.vaultState.collect {}
        }
        try {
            suspend fun drainUntil(predicate: () -> Boolean) {
                repeat(40) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    if (predicate()) return
                    delay(25L)
                }
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
            }

            // Wait for vaultState StateFlow to emit saved profile without blocking Robolectric main looper
            drainUntil { vm.vaultState.value.activeProfile?.id == "retry-o3" }
            assertEquals("retry-o3", vm.vaultState.value.activeProfile?.id)
            val prefs = UserPreferences()

            // First attempt fails -> history keeps user message, error & pending retry prompt populated
            vm.sendChatMessage("How much protein today?", prefs)
            drainUntil { !vm.uiState.value.isSending && vm.uiState.value.errorMessage != null }
            assertEquals(1, vm.uiState.value.messages.size)
            assertEquals("How much protein today?", vm.uiState.value.messages.first().content)
            assertNotNull(vm.uiState.value.errorMessage)
            assertEquals("How much protein today?", vm.uiState.value.failedPendingUserMessage)

            // Retry succeeds -> user message is NOT duplicated and assistant reply is appended cleanly
            vm.retryLastFailedMessage(prefs)
            drainUntil { !vm.uiState.value.isSending && vm.uiState.value.messages.size >= 2 }
            assertEquals(2, vm.uiState.value.messages.size)
            assertEquals(AiMessageRole.USER, vm.uiState.value.messages[0].role)
            assertEquals(AiMessageRole.ASSISTANT, vm.uiState.value.messages[1].role)
            assertEquals("Recovered coach advice!", vm.uiState.value.messages[1].content)
            assertNull(vm.uiState.value.errorMessage)
            assertNull(vm.uiState.value.failedPendingUserMessage)
        } finally {
            collectJob.cancel()
            bridge.shutdown()
        }
    }

    // -------------------------------------------------------------------------
    // #9 — Coordinate Undo Copy with pending food deletion Undo tokens
    // -------------------------------------------------------------------------

    @Test
    fun issue9_undoCopyInvalidatesPendingDeleteOfCopiedMealWhilePreservingUnrelatedUndo() = runBlocking {
        val vm = app.rynpace.github.ui.nutrition.NutritionViewModel(repository, prefsRepo)
        val apr10 = "2026-04-10"
        val apr11 = "2026-04-11"

        // Seed April 10: Bread + Soup
        repository.addFoodLog(
            app.rynpace.github.data.local.FoodLogEntity(
                dateKey = apr10,
                mealSlot = "LUNCH",
                name = "Bread",
                servingGrams = 60.0,
                calories = 220.0,
                proteinG = 8.0,
                carbsG = 42.0,
                fatG = 2.0
            )
        )
        repository.addFoodLog(
            app.rynpace.github.data.local.FoodLogEntity(
                dateKey = apr10,
                mealSlot = "LUNCH",
                name = "Soup",
                servingGrams = 300.0,
                calories = 180.0,
                proteinG = 10.0,
                carbsG = 24.0,
                fatG = 5.0
            )
        )
        // Seed April 11 with an unrelated entry (Coffee)
        val unrelatedId = repository.addFoodLog(
            app.rynpace.github.data.local.FoodLogEntity(
                dateKey = apr11,
                mealSlot = "BREAKFAST",
                name = "Morning Coffee",
                servingGrams = 240.0,
                calories = 45.0,
                proteinG = 2.0,
                carbsG = 5.0,
                fatG = 1.5
            )
        )

        // Copy April 10 -> April 11
        val batch = vm.requestCopyFromDateSuspend(fromDateKey = apr10, toDateKey = apr11, mealSlot = "LUNCH")
        assertNotNull(batch)
        assertEquals(2, batch!!.insertedIds.size)

        // Delete unrelated Coffee AND delete one copied row (Bread)
        val coffeeToken = vm.deleteFoodSuspend(unrelatedId)
        val copiedBreadId = batch.insertedIds.first()
        val breadToken = vm.deleteFoodSuspend(copiedBreadId)
        assertNotNull(coffeeToken)
        assertNotNull(breadToken)

        // Undo Copy -> removes the remaining copied row AND invalidates breadToken, keeping coffeeToken
        val removed = vm.undoLastCopyBatchSuspend()
        assertEquals(1, removed)

        // Attempting to use the invalidated deletion Undo for copied Bread must FAIL (no resurrection!)
        assertFalse(
            "Pending deletion Undo for a copied row must be invalidated by Undo Copy",
            vm.undoFoodDeletionSuspend(breadToken!!.token)
        )
        assertTrue(db.nutritionDao().getFoodLogsByDateOnce(apr11).isEmpty())

        // Unrelated deletion Undo (Coffee) must STILL work cleanly
        assertTrue(
            "Unrelated pending deletion Undo must stay usable after Undo Copy",
            vm.undoFoodDeletionSuspend(coffeeToken!!.token)
        )
        val afterUnrelatedRestore = db.nutritionDao().getFoodLogsByDateOnce(apr11)
        assertEquals(listOf(unrelatedId), afterUnrelatedRestore.map { it.id })
        assertEquals(45.0, afterUnrelatedRestore.sumOf { it.calories }, 0.01)
        assertEquals(2.0, afterUnrelatedRestore.sumOf { it.proteinG }, 0.01)

        // Reverse order: Copy -> Delete copied Bread -> Undo Delete Bread -> Undo Copy -> both copied rows removed
        val batch2 = vm.requestCopyFromDateSuspend(fromDateKey = apr10, toDateKey = apr11, mealSlot = "LUNCH")
        assertNotNull(batch2)
        val breadToken2 = vm.deleteFoodSuspend(batch2!!.insertedIds.first())!!
        assertTrue(vm.undoFoodDeletionSuspend(breadToken2.token))
        val removed2 = vm.undoLastCopyBatchSuspend()
        assertEquals(2, removed2)
        val finalApr11 = db.nutritionDao().getFoodLogsByDateOnce(apr11)
        assertEquals(listOf(unrelatedId), finalApr11.map { it.id })
        assertEquals(45.0, finalApr11.sumOf { it.calories }, 0.01)
    }

    // -------------------------------------------------------------------------
    // #10 — Single Undo token on concurrent delete + strict monotonic expiry
    // -------------------------------------------------------------------------

    @Test
    fun issue10_concurrentDeleteIssuesSingleTokenAndExpiredTokenNeverRestoresBeforeTimerRuns() = runBlocking {
        // 1) Concurrent deletes on one row issue strictly 1 Undo token
        val vmConcurrent = app.rynpace.github.ui.nutrition.NutritionViewModel(repository, prefsRepo)
        val singleId = repository.addFoodLog(
            app.rynpace.github.data.local.FoodLogEntity(
                dateKey = "2026-04-12",
                mealSlot = "LUNCH",
                name = "Turkey Wrap",
                servingGrams = 50.5,
                calories = 260.0,
                proteinG = 22.0,
                carbsG = 28.0,
                fatG = 6.5
            )
        )
        val results = (1..3).map {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).async {
                vmConcurrent.deleteFoodSuspend(singleId)
            }
        }.map { it.await() }
        val issuedTokens = results.filterNotNull()
        assertEquals("Three concurrent deletes for one row must issue strictly 1 Undo token", 1, issuedTokens.size)
        assertEquals(1, vmConcurrent.pendingDeletedFoods.value.size)

        // 2) Delayed expiry: real time passes beyond expiresAtEpochMs without running queued main-thread callbacks
        val vmDelayed = app.rynpace.github.ui.nutrition.NutritionViewModel(repository, prefsRepo).apply {
            deleteUndoWindowMs = 80L
        }
        val expiryRowId = repository.addFoodLog(
            app.rynpace.github.data.local.FoodLogEntity(
                dateKey = "2026-04-12",
                mealSlot = "DINNER",
                name = "Salmon Bowl",
                servingGrams = 180.0,
                calories = 420.0,
                proteinG = 34.0,
                carbsG = 35.0,
                fatG = 14.0
            )
        )
        val delayedToken = vmDelayed.deleteFoodSuspend(expiryRowId)!!
        Thread.sleep(180L)
        assertTrue(System.currentTimeMillis() > delayedToken.expiresAtEpochMs)
        assertFalse(
            "Expired token must be rejected even if cleanup timer callback has not run yet",
            vmDelayed.undoFoodDeletionSuspend(delayedToken.token)
        )
        assertTrue(db.nutritionDao().getFoodLogsByDateOnce("2026-04-12").isEmpty())

        // 3) Injectable monotonic clock: Undo succeeds 1ms before deadline, fails at deadline even if wall clock rolls back
        var wallClock = 1_700_000_000_000L
        var monoClock = 10_000L
        val vmClock = app.rynpace.github.ui.nutrition.NutritionViewModel(
            repository = repository,
            prefsRepo = prefsRepo,
            wallClockNowMs = { wallClock },
            monotonicNowMs = { monoClock }
        ).apply {
            deleteUndoWindowMs = 1_000L
        }
        val rowA = repository.addFoodLog(
            app.rynpace.github.data.local.FoodLogEntity(dateKey = "2026-04-13", mealSlot = "LUNCH", name = "Food A", servingGrams = 50.5, calories = 100.0, proteinG = 5.0, carbsG = 10.0, fatG = 3.0)
        )
        val rowB = repository.addFoodLog(
            app.rynpace.github.data.local.FoodLogEntity(dateKey = "2026-04-13", mealSlot = "LUNCH", name = "Food B", servingGrams = 80.0, calories = 200.0, proteinG = 12.0, carbsG = 20.0, fatG = 6.0)
        )
        val tokA = vmClock.deleteFoodSuspend(rowA)!!
        val tokB = vmClock.deleteFoodSuspend(rowB)!!

        // 1 ms before deadline -> tokA succeeds
        wallClock += 999L
        monoClock += 999L
        assertTrue(vmClock.undoFoodDeletionSuspend(tokA.token))

        // At deadline (even if wall clock jumped backward!) -> tokB rejected by monotonic clock
        wallClock -= 5_000L
        monoClock += 1L
        assertFalse(vmClock.undoFoodDeletionSuspend(tokB.token))

        val apr13Rows = db.nutritionDao().getFoodLogsByDateOnce("2026-04-13")
        assertEquals(listOf(rowA), apr13Rows.map { it.id })
        assertEquals(50.5, apr13Rows.single().servingGrams, 0.001)
    }

    // -------------------------------------------------------------------------
    // #107 — Malformed optional Open Food Facts metadata preserves nutrition
    // -------------------------------------------------------------------------

    @Test
    fun issue107_openFoodFactsMalformedOptionalMetadataPreservesNutritionAndErrorCategories() = runBlocking {
        var nextStatusCode = 200
        var nextBody = ""
        var throwIo: Boolean = false

        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                if (throwIo) throw java.io.IOException("Simulated offline transport")
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(nextStatusCode)
                    .message("Mock")
                    .body(nextBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val prodApi = app.rynpace.github.data.network.OpenFoodFactsApi.create(
            baseUrl = "https://world.openfoodfacts.org/",
            customClient = mockClient
        )
        val prodRepo = CoreMetricRepository(db, prodApi)

        // 1) Exact repro from #107: labels_tags is blank string ""
        nextStatusCode = 200
        nextBody = """{"status":1,"code":"5000112637922","product":{"code":"5000112637922","product_name":"Oats","labels_tags":"","nutriments":{"energy-kcal_100g":350,"proteins_100g":"12.0"}}}"""
        val oatsRes = prodRepo.lookupBarcode("5000112637922")
        assertTrue("Blank optional labels_tags must NOT discard Oats nutrition: ${oatsRes.exceptionOrNull()}", oatsRes.isSuccess)
        val oats = oatsRes.getOrThrow()
        assertEquals("Oats", oats.name)
        assertEquals(350.0, oats.measuredKcalPer100g!!, 0.01)
        assertEquals(12.0, oats.measuredProteinPer100g!!, 0.01)
        assertFalse("Blank labels_tags should be treated as unknown metadata", oats.hasLabelsMetadata)
        assertFalse("Omitted allergens_tags should be treated as unknown metadata", oats.hasAllergenMetadata)
        val warnings = app.rynpace.github.ui.nutrition.DietaryAlertEvaluator.evaluate(oats, setOf("GLUTEN"))
        assertTrue(
            "Missing allergen metadata must remain UNCERTAIN rather than confirmed allergen-free",
            warnings.any { it.severity == app.rynpace.github.ui.nutrition.DietaryWarningSeverity.UNCERTAIN }
        )

        // 2) Malformed object/number/null tag fields & mixed valid array preserve product & valid tags
        nextBody = """{
            "status": 1,
            "code": "5000112637923",
            "product": {
                "code": "5000112637923",
                "product_name": "Greek Yogurt",
                "labels_tags": {"unexpected": true},
                "additives_tags": null,
                "categories_tags": 42,
                "allergens_tags": ["en:milk", null, 123],
                "traces_tags": "",
                "nutriments": {"energy-kcal_100g": 95, "proteins_100g": 10.0, "carbohydrates_100g": 4.0, "fat_100g": 4.0}
            }
        }"""
        val yogurt = prodRepo.lookupBarcode("5000112637923").getOrThrow()
        assertEquals("Greek Yogurt", yogurt.name)
        assertEquals(95.0, yogurt.measuredKcalPer100g!!, 0.01)
        assertEquals(listOf("Milk"), yogurt.allergens)
        assertTrue(yogurt.hasAllergenMetadata)
        assertFalse(yogurt.hasLabelsMetadata)

        // 3) Confirmed empty array allergens_tags: [] stays distinct from null/malformed
        nextBody = """{"status":1,"code":"5000112637924","product":{"code":"5000112637924","product_name":"Plain Rice","allergens_tags":[],"labels_tags":["en:organic"],"nutriments":{"energy-kcal_100g":130,"proteins_100g":2.7}}}"""
        val rice = prodRepo.lookupBarcode("5000112637924").getOrThrow()
        assertTrue(rice.hasAllergenMetadata)
        assertTrue(rice.allergens.isEmpty())
        assertTrue(rice.hasLabelsMetadata)
        assertTrue(rice.isOrganic)

        // 4) Unreadable top-level payloads still fail with MALFORMED_RESPONSE
        nextBody = """<html><body>Bad Gateway</body></html>"""
        val malformedErr = prodRepo.lookupBarcode("5000112637925").exceptionOrNull() as app.rynpace.github.data.network.BarcodeLookupException
        assertEquals(app.rynpace.github.data.network.BarcodeLookupFailureReason.MALFORMED_RESPONSE, malformedErr.reason)

        // 5) Distinct HTTP 404, 429, and offline transport failure categories remain intact
        nextStatusCode = 404
        nextBody = """{"status":0}"""
        val err404 = prodRepo.lookupBarcode("5000112637926").exceptionOrNull() as app.rynpace.github.data.network.BarcodeLookupException
        assertEquals(app.rynpace.github.data.network.BarcodeLookupFailureReason.NOT_FOUND, err404.reason)

        nextStatusCode = 429
        nextBody = """{"error":"rate limited"}"""
        val err429 = prodRepo.lookupBarcode("5000112637927").exceptionOrNull() as app.rynpace.github.data.network.BarcodeLookupException
        assertEquals(app.rynpace.github.data.network.BarcodeLookupFailureReason.RATE_LIMITED, err429.reason)

        throwIo = true
        val errNet = prodRepo.lookupBarcode("5000112637928").exceptionOrNull() as app.rynpace.github.data.network.BarcodeLookupException
        assertEquals(app.rynpace.github.data.network.BarcodeLookupFailureReason.OFFLINE_OR_NETWORK, errNet.reason)
    }

    // --- Test Helpers ---

    private fun fakeUpgradeResponse(request: Request): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(101)
            .message("Switching Protocols")
            .build()

    private class FakeWebSocket(
        private val req: Request,
        private val sentFrames: CopyOnWriteArrayList<String>
    ) : WebSocket {
        override fun request(): Request = req
        override fun queueSize(): Long = 0L
        override fun send(text: String): Boolean {
            sentFrames.add(text)
            return true
        }
        override fun send(bytes: ByteString): Boolean = true
        override fun close(code: Int, reason: String?): Boolean = true
        override fun cancel() {}
    }
}
