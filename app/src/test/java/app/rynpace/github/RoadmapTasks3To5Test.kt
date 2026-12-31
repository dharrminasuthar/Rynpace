package app.rynpace.github

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.platform.LiveRestTimerNotifier
import app.rynpace.github.data.platform.LocalLanSyncServer
import app.rynpace.github.data.platform.ReminderTapDestination
import app.rynpace.github.data.platform.RestTimerActionReceiver
import app.rynpace.github.data.platform.RestTimerNotificationBus
import app.rynpace.github.data.platform.RestTimerNotificationCommand
import app.rynpace.github.data.platform.SmartNudgeEngine
import app.rynpace.github.data.platform.SmartNudgeInput
import app.rynpace.github.data.platform.SmartNudgeType
import app.rynpace.github.data.preferences.ReminderPrivacy
import app.rynpace.github.data.preferences.WaterUnit
import app.rynpace.github.shared.store.RynpaceDiaryState
import app.rynpace.github.shared.sync.SharedLanSyncProtocol
import app.rynpace.github.widget.CoreMetricWidgetProvider
import app.rynpace.github.widget.WidgetTelemetrySnapshot
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoadmapTasks3To5Test {

    @Test
    fun task3_restTimerActionReceiverEmitsAdd30sAndSkipCommands() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val receiver = RestTimerActionReceiver()

        val firstCmd = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            kotlinx.coroutines.withTimeout(3_000L) { RestTimerNotificationBus.commands.first() }
        }
        receiver.onReceive(context, Intent(RestTimerActionReceiver.ACTION_REST_ADD_30S))
        assertEquals(RestTimerNotificationCommand.ADD_30S, firstCmd.await())

        val secondCmd = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            kotlinx.coroutines.withTimeout(3_000L) { RestTimerNotificationBus.commands.first() }
        }
        receiver.onReceive(context, Intent(RestTimerActionReceiver.ACTION_REST_SKIP))
        assertEquals(RestTimerNotificationCommand.SKIP, secondCmd.await())

        assertEquals("1:30", LiveRestTimerNotifier.formatMmSs(90))
        assertEquals("0:05", LiveRestTimerNotifier.formatMmSs(5))
    }

    @Test
    fun task4_smartNudgeEngineRespectsQuietHoursNeutralModeAndPriority() {
        val quiet = ReminderPrivacy(quiet = true, from = 21, until = 7, neutral = false)
        assertNull(
            SmartNudgeEngine.evaluate(
                SmartNudgeInput(
                    currentHour24 = 22,
                    privacy = quiet,
                    caloriesConsumed = 1200,
                    proteinConsumedG = 60,
                    proteinTargetG = 165,
                    waterMl = 500,
                    waterTargetMl = 3000,
                    hasTrainedToday = false,
                    scheduledRoutineName = "Push Day",
                ),
            ),
        )

        // Evening protein gap nudge
        val proteinNudge = SmartNudgeEngine.evaluate(
            SmartNudgeInput(
                currentHour24 = 19,
                privacy = ReminderPrivacy(quiet = false, neutral = false),
                caloriesConsumed = 1400,
                proteinConsumedG = 90,
                proteinTargetG = 165,
                waterMl = 2200,
                waterTargetMl = 3000,
                hasTrainedToday = true,
            ),
        )
        assertNotNull(proteinNudge)
        assertEquals(SmartNudgeType.PROTEIN_GAP, proteinNudge!!.type)
        assertTrue(proteinNudge.title.contains("75g"))
        assertEquals(ReminderTapDestination.MEAL, proteinNudge.destination)

        // Neutral privacy mode hides health metrics from lock-screen copy
        val neutralNudge = SmartNudgeEngine.evaluate(
            SmartNudgeInput(
                currentHour24 = 18,
                privacy = ReminderPrivacy(quiet = false, neutral = true),
                caloriesConsumed = 1400,
                proteinConsumedG = 80,
                proteinTargetG = 165,
                waterMl = 2500,
                waterTargetMl = 3000,
                hasTrainedToday = true,
            ),
        )
        assertNotNull(neutralNudge)
        assertFalse(neutralNudge!!.title.contains("Protein", ignoreCase = true))
        assertFalse(neutralNudge.body.contains("165"))

        // Afternoon scheduled workout nudge when protein isn't triggered
        val workoutNudge = SmartNudgeEngine.evaluate(
            SmartNudgeInput(
                currentHour24 = 17,
                privacy = ReminderPrivacy(quiet = false, neutral = false),
                caloriesConsumed = 1600,
                proteinConsumedG = 150,
                proteinTargetG = 165,
                waterMl = 2400,
                waterTargetMl = 3000,
                hasTrainedToday = false,
                scheduledRoutineName = "Legs & Core",
            ),
        )
        assertEquals(SmartNudgeType.SCHEDULED_WORKOUT, workoutNudge?.type)
        assertTrue(workoutNudge?.title?.contains("Legs & Core") == true)

        // Midday hydration pace nudge
        val hydrationNudge = SmartNudgeEngine.evaluate(
            SmartNudgeInput(
                currentHour24 = 14,
                privacy = ReminderPrivacy(quiet = false, neutral = false),
                caloriesConsumed = 800,
                proteinConsumedG = 60,
                proteinTargetG = 165,
                waterMl = 750,
                waterTargetMl = 3000,
                hasTrainedToday = true,
            ),
        )
        assertEquals(SmartNudgeType.HYDRATION_PACE, hydrationNudge?.type)
    }

    @Test
    fun task4_widgetRemoteViewsBuildsCleanlyWithProteinAndRoutineTelemetry() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val views = CoreMetricWidgetProvider.buildRemoteViews(
            context = context,
            snapshot = WidgetTelemetrySnapshot(
                caloriesConsumed = 1450,
                calorieTarget = 2250,
                waterMl = 1750,
                waterUnit = WaterUnit.ML,
                steps = 6400,
                readinessScore = 88,
                proteinConsumedG = 112,
                proteinTargetG = 165,
                todayRoutineName = "Push Strength",
                hasTrainedToday = false,
            ),
            minWidthDp = 320,
            minHeightDp = 180,
        )
        assertNotNull(views)
    }

    @Test
    fun task5_localLanSyncServerEnforcesPinLockoutExportImportAndPrivateIpValidation() {
        // URL validation strictly blocks public hosts and allows RFC1918 + loopback
        assertTrue(SharedLanSyncProtocol.validateLocalSyncBaseUrl("http://192.168.1.42:8765").isSuccess)
        assertTrue(SharedLanSyncProtocol.validateLocalSyncBaseUrl("http://10.0.0.12:8765").isSuccess)
        assertTrue(SharedLanSyncProtocol.validateLocalSyncBaseUrl("http://127.0.0.1:8765").isSuccess)
        assertTrue(SharedLanSyncProtocol.validateLocalSyncBaseUrl("http://8.8.8.8:8765").isFailure)
        assertTrue(SharedLanSyncProtocol.validateLocalSyncBaseUrl("https://evil.example.com:8765").isFailure)

        val expectedEnvelope = SharedLanSyncProtocol.encodeEnvelope(
            state = RynpaceDiaryState(calorieTarget = 2400, waterMl = 1500),
            deviceName = "Pixel Test",
            exportedAtEpochMs = 1700000000000L,
        )
        var importedBody: String? = null
        val server = LocalLanSyncServer(
            exportPayloadProvider = { expectedEnvelope },
            importPayloadConsumer = { body ->
                importedBody = body
                Result.success("Imported OK")
            },
        )
        val (port, pin) = server.start(bindAddress = InetAddress.getByName("127.0.0.1"), requestedPort = 0)
        try {
            assertTrue(SharedLanSyncProtocol.isValidPairingPin(pin))

            // 1. Status endpoint is reachable without PIN and leaks no user records
            val (statusCode, statusBody) = httpRequest("GET", "http://127.0.0.1:$port${SharedLanSyncProtocol.PATH_STATUS}")
            assertEquals(200, statusCode)
            assertTrue(statusBody.contains("\"ready\":true"))

            // 2. Wrong PIN returns 401
            val wrongPin = if (pin == "000000") "999999" else "000000"
            val (badCode, _) = httpRequest(
                "GET",
                "http://127.0.0.1:$port${SharedLanSyncProtocol.PATH_EXPORT}",
                pin = wrongPin,
            )
            assertEquals(401, badCode)

            // 3. Valid PIN exports portable envelope
            val (exportCode, exportBody) = httpRequest(
                "GET",
                "http://127.0.0.1:$port${SharedLanSyncProtocol.PATH_EXPORT}",
                pin = pin,
            )
            assertEquals(200, exportCode)
            val decoded = SharedLanSyncProtocol.decodeEnvelope(exportBody).getOrThrow()
            assertEquals("Pixel Test", decoded.deviceName)
            assertEquals(2400, decoded.diaryState.calorieTarget)
            assertEquals(1500, decoded.diaryState.waterMl)

            // 4. Valid PIN imports snapshot
            val (importCode, importResp) = httpRequest(
                "POST",
                "http://127.0.0.1:$port${SharedLanSyncProtocol.PATH_IMPORT}",
                pin = pin,
                body = expectedEnvelope,
            )
            assertEquals(200, importCode)
            assertTrue(importResp.contains("\"ok\":true"))
            assertEquals(expectedEnvelope, importedBody)

            // 5. Repeated invalid PINs lock session (403)
            repeat(LocalLanSyncServer.MAX_PIN_FAILURES) {
                httpRequest("GET", "http://127.0.0.1:$port${SharedLanSyncProtocol.PATH_EXPORT}", pin = wrongPin)
            }
            val (lockedCode, _) = httpRequest(
                "GET",
                "http://127.0.0.1:$port${SharedLanSyncProtocol.PATH_EXPORT}",
                pin = pin,
            )
            assertEquals(403, lockedCode)
        } finally {
            server.stop()
        }
    }

    private fun httpRequest(
        method: String,
        url: String,
        pin: String? = null,
        body: String? = null,
    ): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5000
            readTimeout = 5000
            if (pin != null) setRequestProperty(SharedLanSyncProtocol.HEADER_PAIRING_PIN, pin)
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                val bytes = body.toByteArray(Charsets.UTF_8)
                setFixedLengthStreamingMode(bytes.size)
                outputStream.use { it.write(bytes) }
            }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        return code to text
    }
}
