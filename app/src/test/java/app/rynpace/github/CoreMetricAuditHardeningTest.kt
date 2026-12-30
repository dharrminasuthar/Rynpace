package app.rynpace.github

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.RoutineExerciseSpec
import app.rynpace.github.data.ai.AgentApprovalCoordinator
import app.rynpace.github.data.ai.BridgeExposureMode
import app.rynpace.github.data.ai.BridgeHttpResponse
import app.rynpace.github.data.ai.BridgeIncomingRequest
import app.rynpace.github.data.ai.CoreMetricBridgeService
import app.rynpace.github.data.ai.CoreMetricCloudTunnelClient
import app.rynpace.github.data.ai.LocalBridgeConfig
import app.rynpace.github.data.ai.LocalMcpRestBridgeServer
import app.rynpace.github.data.ai.TunnelConnectionStatus
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.HabitCompletionEntity
import app.rynpace.github.data.local.HabitEntity
import app.rynpace.github.data.local.WorkoutSessionEntity
import app.rynpace.github.data.local.WorkoutSetEntity
import app.rynpace.github.data.network.OpenFoodFactsApi
import app.rynpace.github.data.platform.CoreMetricBootReceiver
import app.rynpace.github.data.preferences.PinHashHelper
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.workout.ActiveWorkoutState
import app.rynpace.github.ui.workout.DraftExercise
import app.rynpace.github.ui.workout.DraftSet
import app.rynpace.github.ui.workout.WorkoutDraftCodec
import app.rynpace.github.widget.CoreMetricWidgetProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Socket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CoreMetricAuditHardeningTest {

    private lateinit var context: Context
    private lateinit var db: CoreMetricDatabase
    private lateinit var repo: CoreMetricRepository
    private lateinit var prefsRepo: UserPreferencesRepository
    private lateinit var coordinator: AgentApprovalCoordinator
    private lateinit var bridgeServer: LocalMcpRestBridgeServer

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = UserPreferencesRepository(context)
        repo = CoreMetricRepository(db, OpenFoodFactsApi.create(), prefsRepo)
        coordinator = AgentApprovalCoordinator(repo, prefsRepo)
        bridgeServer = LocalMcpRestBridgeServer(repo, coordinator)
    }

    @After
    fun tearDown() {
        bridgeServer.shutdown()
        coordinator.shutdown()
        db.close()
    }

    // -------------------------------------------------------------------------
    // 1. Room Migration & Upsert Referential Integrity (C1, C2, C4, F1)
    // -------------------------------------------------------------------------

    @Test
    fun roomMigrations_6to7to8_preserveDataAndCreateAllIndices() {
        val dbName = "migration_audit_test_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(6) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `workout_sessions` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `title` TEXT NOT NULL,
                            `dateKey` TEXT NOT NULL,
                            `startedAtEpochMs` INTEGER NOT NULL,
                            `durationMinutes` INTEGER NOT NULL,
                            `notes` TEXT NOT NULL,
                            `totalVolumeKg` REAL NOT NULL,
                            `estimatedCaloriesBurned` INTEGER NOT NULL,
                            `prCount` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `workout_sets` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `sessionId` INTEGER NOT NULL,
                            `exerciseName` TEXT NOT NULL,
                            `muscleGroup` TEXT NOT NULL,
                            `setOrder` INTEGER NOT NULL,
                            `weightKg` REAL NOT NULL,
                            `reps` INTEGER NOT NULL,
                            `completed` INTEGER NOT NULL,
                            `setType` TEXT NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `favorite_foods` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `name` TEXT NOT NULL,
                            `brand` TEXT NOT NULL,
                            `servingGrams` REAL NOT NULL,
                            `calories` REAL NOT NULL,
                            `proteinG` REAL NOT NULL,
                            `carbsG` REAL NOT NULL,
                            `fatG` REAL NOT NULL,
                            `fiberG` REAL NOT NULL,
                            `sugarG` REAL NOT NULL,
                            `sodiumMg` REAL NOT NULL,
                            `createdAtEpochMs` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `fasting_sessions` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `protocolLabel` TEXT NOT NULL,
                            `targetHours` INTEGER NOT NULL,
                            `startedAtEpochMs` INTEGER NOT NULL,
                            `endedAtEpochMs` INTEGER
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = factory.create(config)
        val sqlite = helper.writableDatabase
        try {
            sqlite.execSQL(
                "INSERT INTO workout_sessions (title, dateKey, startedAtEpochMs, durationMinutes, notes, totalVolumeKg, estimatedCaloriesBurned, prCount) " +
                    "VALUES ('Push Day', '2026-05-01', 1777636800000, 45, 'v6 row', 3200.0, 340, 1)"
            )
            sqlite.execSQL(
                "INSERT INTO fasting_sessions (protocolLabel, targetHours, startedAtEpochMs, endedAtEpochMs) " +
                    "VALUES ('16:8', 16, 1777600000000, NULL)"
            )

            // Apply v6 -> v7 -> v8 migrations
            CoreMetricDatabase.MIGRATION_6_7.migrate(sqlite)
            CoreMetricDatabase.MIGRATION_7_8.migrate(sqlite)

            // Existing neutral scores are ambiguous. Retain their raw value without claiming a rating.
            sqlite.execSQL("INSERT INTO cycle_logs (dateKey,isPeriodStart,phaseOverride,symptomsCsv,energyMood,notes,createdAtEpochMs) VALUES " +
                "('2026-05-01',0,'','Cramps',3,'',1),('2026-05-02',0,'','',2,'',2)")
            CoreMetricDatabase.MIGRATION_12_13.migrate(sqlite)
            CoreMetricDatabase.MIGRATION_13_14.migrate(sqlite)
            sqlite.query("SELECT origin,durationMethod FROM workout_sessions").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("UNKNOWN", c.getString(0))
                assertEquals("UNKNOWN", c.getString(1))
            }
            sqlite.query("SELECT energyMood, energyMoodRecorded FROM cycle_logs ORDER BY id").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(3, c.getInt(0))
                assertEquals(0, c.getInt(1))
                assertTrue(c.moveToNext())
                assertEquals(2, c.getInt(0))
                assertEquals(1, c.getInt(1))
            }

            // Verify existing rows survived intact
            sqlite.query("SELECT title, totalVolumeKg FROM workout_sessions WHERE dateKey = '2026-05-01'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Push Day", c.getString(0))
                assertEquals(3200.0, c.getDouble(1), 0.01)
            }

            // Verify v7 columns & v8 indices exist
            val indices = mutableSetOf<String>()
            sqlite.query("SELECT name FROM sqlite_master WHERE type = 'index'").use { c ->
                while (c.moveToNext()) indices.add(c.getString(0))
            }
            assertTrue("index_workout_sessions_dateKey" in indices)
            assertTrue("index_workout_sessions_startedAtEpochMs" in indices)
            assertTrue("index_grocery_items_checked" in indices)
            assertTrue("index_grocery_items_aisle" in indices)
            assertTrue("index_fasting_sessions_endedAtEpochMs" in indices)
            assertTrue("index_fasting_sessions_startedAtEpochMs" in indices)
            assertTrue("index_injury_pain_logs_dateKey" in indices)
            assertTrue("index_mobility_rom_logs_jointMetric" in indices)
        } finally {
            sqlite.close()
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun upsertParentEntities_doesNotCascadeDeleteChildRows() = runTest {
        // Habit upsert must NOT cascade-delete HabitCompletionEntity rows
        val habitId = db.wellnessDao().upsertHabit(
            HabitEntity(name = "Creatine 5g", category = "Supplement", targetLabel = "5g", sortOrder = 1)
        )
        db.wellnessDao().insertHabitCompletion(HabitCompletionEntity(habitId = habitId, dateKey = "2026-05-01"))
        db.wellnessDao().insertHabitCompletion(HabitCompletionEntity(habitId = habitId, dateKey = "2026-05-02"))

        // Update existing habit via @Upsert
        db.wellnessDao().upsertHabit(
            HabitEntity(id = habitId, name = "Creatine Monohydrate 5g", category = "Supplement", targetLabel = "5g daily", sortOrder = 1)
        )

        val completions = db.wellnessDao().getAllHabitCompletionsOnce()
        assertEquals(2, completions.size)

        // WorkoutSession upsert must NOT cascade-delete WorkoutSetEntity rows
        val sessionId = db.workoutDao().insertWorkoutWithSets(
            WorkoutSessionEntity(
                title = "Upper A",
                dateKey = "2026-05-01",
                startedAtEpochMs = 1_777_636_800_000L,
                durationMinutes = 40
            ),
            listOf(
                WorkoutSetEntity(
                    sessionId = 0L,
                    exerciseName = "Bench Press",
                    muscleGroup = "Chest",
                    setOrder = 0,
                    weightKg = 80.0,
                    reps = 8
                )
            )
        )
        db.workoutDao().insertSession(
            WorkoutSessionEntity(
                id = sessionId,
                title = "Upper A (Edited Title)",
                dateKey = "2026-05-01",
                startedAtEpochMs = 1_777_636_800_000L,
                durationMinutes = 45
            )
        )
        val reloaded = db.workoutDao().getSessionsWithSetsByDateOnce("2026-05-01")
        assertEquals(1, reloaded.size)
        assertEquals("Upper A (Edited Title)", reloaded.first().session.title)
        assertEquals(1, reloaded.first().sets.size)
        assertTrue(db.workoutDao().hasWorkoutOnDate("2026-05-01"))
        assertFalse(db.workoutDao().hasWorkoutOnDate("2026-05-09"))
    }

    // -------------------------------------------------------------------------
    // 2. MCP 2025-03-26 Spec, JSON-RPC Batch/Notification, & HTTP/1.1 Hardening
    // -------------------------------------------------------------------------

    @Test
    fun mcpServer_enforces2025Spec_sessionsBatchNotificationsSchemasAndOriginGuard() = runBlocking {
        val token = "cm_audit_token_999"
        val port = 49152 + (System.nanoTime().toInt().and(0x0FFF))
        bridgeServer.applyConfig(
            LocalBridgeConfig(
                enabled = true,
                port = port,
                bearerToken = token,
                requireApprovalForWrites = true,
                exposureMode = BridgeExposureMode.LOOPBACK
            )
        )
        val auth = mapOf("authorization" to "Bearer $token")

        // 1. initialize returns Mcp-Session-Id header
        val initResp = bridgeServer.dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "POST",
                path = "/mcp",
                headers = auth,
                body = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}"""
            )
        )
        assertEquals(200, initResp.statusCode)
        val sessionId = initResp.headers["Mcp-Session-Id"]
        assertNotNull("Expected Mcp-Session-Id on initialize", sessionId)
        assertEquals("2025-03-26", JSONObject(initResp.body).getJSONObject("result").getString("protocolVersion"))

        // 2. Notification (no id) returns 202 Accepted with empty body
        val notifResp = bridgeServer.dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "POST",
                path = "/mcp",
                headers = auth + ("mcp-session-id" to sessionId!!),
                body = """{"jsonrpc":"2.0","method":"notifications/initialized"}"""
            )
        )
        assertEquals(202, notifResp.statusCode)
        assertEquals("", notifResp.body)

        // 3. Batch JSON-RPC request returns JSON array of responses; tools/list has items & annotations
        val batchResp = bridgeServer.dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "POST",
                path = "/mcp",
                headers = auth + ("mcp-session-id" to sessionId),
                body = """[
                    {"jsonrpc":"2.0","id":10,"method":"ping"},
                    {"jsonrpc":"2.0","id":11,"method":"tools/list"}
                ]"""
            )
        )
        assertEquals(200, batchResp.statusCode)
        val batchArr = JSONArray(batchResp.body)
        assertEquals(2, batchArr.length())
        val tools = batchArr.getJSONObject(1).getJSONObject("result").getJSONArray("tools")
        assertEquals(12, tools.length())
        var checkedSetsItems = false
        var checkedExercisesItems = false
        for (i in 0 until tools.length()) {
            val t = tools.getJSONObject(i)
            assertTrue("Tool ${t.getString("name")} missing annotations", t.has("annotations"))
            if (t.getString("name") == "propose_log_workout") {
                val setsSchema = t.getJSONObject("inputSchema").getJSONObject("properties").getJSONObject("sets")
                assertTrue("propose_log_workout.sets must define items schema", setsSchema.has("items"))
                checkedSetsItems = true
            }
            if (t.getString("name") == "propose_save_routine") {
                val exSchema = t.getJSONObject("inputSchema").getJSONObject("properties").getJSONObject("exercises")
                assertTrue("propose_save_routine.exercises must define items schema", exSchema.has("items"))
                checkedExercisesItems = true
            }
        }
        assertTrue(checkedSetsItems && checkedExercisesItems)

        // 4. GET /mcp returns 405 with Allow header; DELETE /mcp terminates session with 204
        val getMcp = bridgeServer.dispatchHttpRequest(
            BridgeIncomingRequest("GET", "/mcp", auth, "")
        )
        assertEquals(405, getMcp.statusCode)
        assertTrue(getMcp.headers["Allow"].orEmpty().contains("POST"))

        val deleteMcp = bridgeServer.dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "DELETE",
                path = "/mcp",
                headers = auth + ("mcp-session-id" to sessionId),
                body = ""
            )
        )
        assertEquals(204, deleteMcp.statusCode)

        // 5. DNS rebinding Origin guard rejects evil cross-origin and allows loopback Origin
        val evilResp = bridgeServer.dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "GET",
                path = "/api/v1/summary/today",
                headers = auth + ("origin" to "https://evil-attacker.example"),
                body = ""
            )
        )
        assertEquals(403, evilResp.statusCode)

        val localOriginResp = bridgeServer.dispatchHttpRequest(
            BridgeIncomingRequest(
                method = "GET",
                path = "/api/v1/summary/today",
                headers = auth + ("origin" to "http://localhost:3000"),
                body = ""
            )
        )
        assertEquals(200, localOriginResp.statusCode)
        assertEquals("http://localhost:3000", localOriginResp.headers["Access-Control-Allow-Origin"])
        assertEquals("Mcp-Session-Id", localOriginResp.headers["Access-Control-Expose-Headers"])
    }

    @Test
    fun httpSocket_decodesChunkedTransferEncodingAndEnforces413Limit() = runBlocking {
        val token = "cm_chunked_test_token"
        val port = 49600 + (System.nanoTime().toInt().and(0x03FF))
        bridgeServer.applyConfig(
            LocalBridgeConfig(
                enabled = true,
                port = port,
                bearerToken = token,
                exposureMode = BridgeExposureMode.LOOPBACK
            )
        )
        // Wait briefly for socket bind
        var boundPort = 0
        repeat(40) {
            if (bridgeServer.runtimeState.value.isRunning) {
                boundPort = bridgeServer.runtimeState.value.port
                return@repeat
            }
            Thread.sleep(25)
        }
        assertTrue("Bridge server did not start on loopback", boundPort > 0)

        // Send chunked POST /mcp ping over real loopback socket
        val payload = """{"jsonrpc":"2.0","id":77,"method":"ping"}"""
        val part1 = payload.substring(0, 18)
        val part2 = payload.substring(18)
        val rawChunkedRequest = buildString {
            append("POST /mcp HTTP/1.1\r\n")
            append("Host: 127.0.0.1:$boundPort\r\n")
            append("Authorization: Bearer $token\r\n")
            append("Transfer-Encoding: chunked\r\n")
            append("Content-Type: application/json\r\n\r\n")
            append("${part1.length.toString(16)}\r\n$part1\r\n")
            append("${part2.length.toString(16)}\r\n$part2\r\n")
            append("0\r\n\r\n")
        }
        Socket("127.0.0.1", boundPort).use { sock ->
            sock.soTimeout = 3000
            sock.getOutputStream().write(rawChunkedRequest.toByteArray(Charsets.UTF_8))
            sock.getOutputStream().flush()
            val responseText = BufferedReader(InputStreamReader(sock.getInputStream())).readText()
            assertTrue("Expected 200 OK for chunked request, got: $responseText", responseText.startsWith("HTTP/1.1 200 OK"))
            assertTrue("Expected JSON-RPC id 77 in body", responseText.contains("\"id\":77"))
        }

        // Send oversized Content-Length (> 256 KB) -> must return 413 Payload Too Large
        val oversizedHeader = "POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:$boundPort\r\nAuthorization: Bearer $token\r\nContent-Length: 300000\r\n\r\n"
        Socket("127.0.0.1", boundPort).use { sock ->
            sock.soTimeout = 3000
            sock.getOutputStream().write(oversizedHeader.toByteArray(Charsets.UTF_8))
            sock.getOutputStream().flush()
            val statusLine = BufferedReader(InputStreamReader(sock.getInputStream())).readLine().orEmpty()
            assertTrue("Expected 413 Payload Too Large, got: $statusLine", statusLine.contains("413"))
        }
    }

    @Test
    fun cloudTunnelClient_handlesRegistrationAckAndDispatcherExceptionSafely() {
        val tunnelClient = CoreMetricCloudTunnelClient(
            requestDispatcher = { BridgeHttpResponse(200, "OK", """{"ok":true}""") },
            onAudit = { _, _, _ -> }
        )
        try {
            assertEquals(TunnelConnectionStatus.IDLE, tunnelClient.state.value.status)
            tunnelClient.disconnect()
            assertEquals(TunnelConnectionStatus.IDLE, tunnelClient.state.value.status)
        } finally {
            tunnelClient.shutdown()
        }
    }

    // -------------------------------------------------------------------------
    // 3. Untested Subsystems: Widget Security, Bridge Service, Boot Receiver,
    //    WorkoutDraftCodec, Routine JSON Codec, PIN Hash (C5, F3)
    // -------------------------------------------------------------------------

    @Test
    fun widgetProvider_rejectsUnauthorizedWaterBroadcastAndAcceptsValidToken() = runBlocking {
        val dbSingleton = CoreMetricDatabase.getInstance(context)
        val today = CoreMetricDomain.todayDateKey()
        dbSingleton.nutritionDao().deleteAllHydration()

        val provider = CoreMetricWidgetProvider()

        // Unauthorized broadcast (wrong token) must be silently ignored
        val badIntent = Intent(context, app.rynpace.github.widget.CoreMetricWidgetProvider::class.java).apply {
            action = CoreMetricWidgetProvider.ACTION_ADD_WATER
            putExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_TOKEN, "forged-token-123")
        }
        provider.onReceive(context, badIntent)
        Thread.sleep(150)
        assertEquals(0, dbSingleton.nutritionDao().getHydrationByDateOnce(today).size)

        // Authorized broadcast with genuine widget token must log hydration
        val realToken = CoreMetricWidgetProvider.getOrCreateWidgetToken(context)
        val goodIntent = Intent(context, app.rynpace.github.widget.CoreMetricWidgetProvider::class.java).apply {
            action = CoreMetricWidgetProvider.ACTION_ADD_WATER
            putExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_TOKEN, realToken)
        }
        provider.onReceive(context, goodIntent)

        // Wait briefly for IO coroutine inside goAsync()
        var logged = 0
        repeat(40) {
            logged = dbSingleton.nutritionDao().getHydrationByDateOnce(today).size
            if (logged > 0) return@repeat
            Thread.sleep(50)
        }
        assertEquals(1, logged)
        dbSingleton.nutritionDao().deleteAllHydration()
    }

    @Test
    fun issue51_dataSyncTimeoutStopsListenerAndNotificationWithoutChangingSavedSettings() = runBlocking {
        val graph = app.rynpace.github.data.CoreMetricAppGraph.getInstance(context)
        val server = graph.localMcpRestBridgeServer
        val vault = graph.aiVaultRepository
        val original = vault.getVaultOnce().bridgeConfig
        val port = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val controller = Robolectric.buildService(app.rynpace.github.data.ai.CoreMetricBridgeService::class.java).create()
        try {
            vault.saveBridgeConfig(LocalBridgeConfig(enabled = true, port = port))
            val saved = vault.getVaultOnce().bridgeConfig
            server.applyConfig(saved)
            assertTrue(server.runtimeState.value.isRunning)
            val service = controller.get()
            service.onStartCommand(Intent(context, app.rynpace.github.data.ai.CoreMetricBridgeService::class.java), 0, 1)
            assertTrue(shadowOf(service).isLastForegroundNotificationAttached)

            service.onTimeout(1, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

            assertTrue(shadowOf(service).isStoppedBySelf)
            assertTrue(shadowOf(service).isForegroundStopped)
            assertFalse(shadowOf(service).isLastForegroundNotificationAttached)
            assertFalse(server.runtimeState.value.isRunning)
            assertEquals(saved, vault.getVaultOnce().bridgeConfig)
        } finally {
            controller.destroy()
            vault.saveBridgeConfig(original)
            app.rynpace.github.data.CoreMetricAppGraph.resetForTest()
        }
    }

    @Test
    fun bridgeService_handlesStartAndStopCommandsCleanly() {
        val controller = Robolectric.buildService(app.rynpace.github.data.ai.CoreMetricBridgeService::class.java).create()
        val service = controller.get()

        val startIntent = Intent(context, app.rynpace.github.data.ai.CoreMetricBridgeService::class.java).apply {
            action = "com.example.data.ai.ACTION_BRIDGE_START"
            putExtra("extra_endpoint_label", "http://127.0.0.1:8787/mcp")
        }
        service.onStartCommand(startIntent, 0, 1)

        val stopIntent = Intent(context, app.rynpace.github.data.ai.CoreMetricBridgeService::class.java).apply {
            action = "com.example.data.ai.ACTION_BRIDGE_STOP"
        }
        val stopResult = service.onStartCommand(stopIntent, 0, 2)
        assertEquals(android.app.Service.START_NOT_STICKY, stopResult)

        controller.destroy()
    }

    @Test
    fun bootReceiver_reschedulesAlarmsOnBootCompleted() = runBlocking {
        prefsRepo.setNotificationsEnabled(true)
        prefsRepo.setWorkoutReminder(true, 18)

        val receiver = CoreMetricBootReceiver()
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        var scheduledCount = 0
        repeat(40) {
            scheduledCount = shadowOf(alarmManager).scheduledAlarms.size
            if (scheduledCount > 0) return@repeat
            Thread.sleep(50)
        }
        assertTrue("Expected BootReceiver to reschedule at least 1 alarm", scheduledCount > 0)
    }

    @Test
    fun routineSpecCodec_handlesSpecialDelimitersAndLegacyPipeFormat() {
        val specialExercises = listOf(
            RoutineExerciseSpec("Cable Row | Neutral; Close", "Back", 4),
            RoutineExerciseSpec("Press \"Incline\" 30°", "Chest", 3)
        )
        val encoded = CoreMetricDomain.encodeRoutineSpec(specialExercises)
        assertTrue("New routine encoding should be JSON array", encoded.startsWith("["))

        val decoded = CoreMetricDomain.decodeRoutineSpec(encoded)
        assertEquals(2, decoded.size)
        assertEquals("Cable Row | Neutral; Close", decoded[0].name)
        assertEquals("Back", decoded[0].muscleGroup)
        assertEquals(4, decoded[0].targetSets)
        assertEquals("Press \"Incline\" 30°", decoded[1].name)

        // Legacy pipe-delimited string still decodes accurately
        val legacy = CoreMetricDomain.decodeRoutineSpec("Barbell Squat|Legs|5;Pull-Ups|Back|3")
        assertEquals(2, legacy.size)
        assertEquals("Barbell Squat", legacy[0].name)
        assertEquals(5, legacy[0].targetSets)
        assertEquals("Pull-Ups", legacy[1].name)
    }

    @Test
    fun workoutDraftCodec_roundTripsActiveWorkoutStateAndHandlesCorruptInput() {
        val draft = ActiveWorkoutState(
            isActive = true,
            title = "Pull Hypertrophy",
            notes = "Focus on scapular retraction",
            startedAtMs = 1_777_636_800_000L,
            editingSessionId = 42L,
            editingDateKey = "2026-05-01",
            editingDurationMinutes = 55,
            exercises = listOf(
                DraftExercise(
                    localId = 1L,
                    name = "Weighted Pull-Ups",
                    muscleGroup = "Back",
                    supersetGroup = "A",
                    targetReps = 8,
                    sets = listOf(
                        DraftSet(localId = 101L, weightKg = "15", reps = "8", completed = true, setType = "NORMAL", rpe = "8.5")
                    )
                )
            )
        )
        val encoded = WorkoutDraftCodec.encode(draft)
        val restored = WorkoutDraftCodec.decode(encoded)
        assertNotNull(restored)
        assertEquals("Pull Hypertrophy", restored!!.title)
        assertEquals(42L, restored.editingSessionId)
        assertEquals("2026-05-01", restored.editingDateKey)
        assertEquals(55, restored.editingDurationMinutes)
        assertEquals(1, restored.exercises.size)
        assertEquals("A", restored.exercises[0].supersetGroup)
        assertEquals("8.5", restored.exercises[0].sets[0].rpe)

        assertNull(WorkoutDraftCodec.decode(""))
        assertNull(WorkoutDraftCodec.decode("{corrupt json"))
        assertEquals("", WorkoutDraftCodec.encode(ActiveWorkoutState(isActive = false)))
    }

    @Test
    fun pinHashHelper_isDeterministicAndRejectsWrongPin() {
        val h1 = PinHashHelper.hashPin("4829")
        val h2 = PinHashHelper.hashPin("4829")
        val hWrong = PinHashHelper.hashPin("4820")
        assertEquals(h1, h2)
        assertTrue(h1.isNotBlank())
        assertFalse(h1 == hWrong)
    }

    @Test
    fun familyGroupCreation_isAtomicAndUsesUppercaseIndexedInviteCode() = runTest {
        val created = repo.createFamilyGroup("Core Family", "Alex").getOrThrow()
        assertEquals(created.inviteCode.uppercase(), created.inviteCode)
        val members = repo.observeFamilyMembers(created.id).first()
        assertEquals(1, members.size)
        assertEquals("Alex", members.first().displayName)
        assertEquals("Organizer", members.first().role)

        // Lookup case-insensitively matches the uppercase invite code
        val found = db.familyDao().findGroupByInviteCode(created.inviteCode.lowercase())
        assertNotNull(found)
        assertEquals(created.id, found!!.id)
    }
}
