package app.rynpace.github.data.platform

import app.rynpace.github.shared.sync.SharedLanSyncProtocol
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Ephemeral, PIN-paired local Wi-Fi HTTP sync server for Android ↔ iOS transfer with zero cloud servers.
 * - Requires a one-time 6-digit pairing PIN in X-Rynpace-Pin (constant-time verified)
 * - Auto-locks after 5 invalid PIN attempts
 * - Auto-expires after 10 minutes
 * - Caps request bodies to 4 MiB
 */
class LocalLanSyncServer(
    private val exportPayloadProvider: () -> String,
    private val importPayloadConsumer: (String) -> Result<String>,
    private val ttlMs: Long = DEFAULT_TTL_MS,
) {
    private val running = AtomicBoolean(false)
    private val failedAttempts = AtomicInteger(0)
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    var pairingPin: String = ""
        private set

    @Volatile
    var boundPort: Int = 0
        private set

    @Volatile
    var expiresAtEpochMs: Long = 0L
        private set

    val isRunning: Boolean
        get() = running.get() && System.currentTimeMillis() < expiresAtEpochMs

    fun start(bindAddress: InetAddress? = null, requestedPort: Int = 0): Pair<Int, String> {
        stop()
        val pin = generateSixDigitPin()
        val socket = if (bindAddress != null) {
            ServerSocket(requestedPort, 8, bindAddress)
        } else {
            ServerSocket(requestedPort, 8)
        }
        serverSocket = socket
        pairingPin = pin
        boundPort = socket.localPort
        expiresAtEpochMs = System.currentTimeMillis() + ttlMs
        failedAttempts.set(0)
        running.set(true)

        executor.execute {
            while (running.get()) {
                try {
                    val client = socket.accept()
                    executor.execute { handleClient(client) }
                } catch (_: Throwable) {
                    if (!running.get()) break
                }
            }
        }
        return boundPort to pin
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        pairingPin = ""
        boundPort = 0
        expiresAtEpochMs = 0L
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 10_000
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                writeResponse(output, 400, """{"error":"Malformed request"}""")
                return
            }
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore('?')

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                val sep = line.indexOf(':')
                if (sep > 0) {
                    headers[line.substring(0, sep).trim().lowercase()] = line.substring(sep + 1).trim()
                }
            }

            val now = System.currentTimeMillis()
            if (!running.get() || now >= expiresAtEpochMs) {
                stop()
                writeResponse(output, 410, """{"error":"Pairing session expired. Start a new Wi-Fi sync session."}""")
                return
            }

            if (method == "GET" && path == SharedLanSyncProtocol.PATH_STATUS) {
                val remainingSec = ((expiresAtEpochMs - now) / 1000L).coerceAtLeast(0L)
                writeResponse(output, 200, """{"ready":true,"protocol":1,"expiresInSec":$remainingSec}""")
                return
            }

            if (failedAttempts.get() >= MAX_PIN_FAILURES) {
                writeResponse(output, 403, """{"error":"Too many failed PIN attempts. Restart sync to generate a new PIN."}""")
                return
            }

            val suppliedPin = headers[SharedLanSyncProtocol.HEADER_PAIRING_PIN.lowercase()].orEmpty()
            if (pairingPin.isEmpty() || !SharedLanSyncProtocol.constantTimeEquals(pairingPin, suppliedPin)) {
                failedAttempts.incrementAndGet()
                writeResponse(output, 401, """{"error":"Invalid pairing PIN."}""")
                return
            }

            when {
                method == "GET" && path == SharedLanSyncProtocol.PATH_EXPORT -> {
                    val payload = runCatching { exportPayloadProvider() }
                    payload.onSuccess { body ->
                        writeResponse(output, 200, body)
                    }.onFailure { err ->
                        writeResponse(output, 500, """{"error":"Export failed: ${escapeJson(err.message.orEmpty())}"}""")
                    }
                }
                method == "POST" && path == SharedLanSyncProtocol.PATH_IMPORT -> {
                    val contentLength = headers["content-length"]?.toIntOrNull() ?: -1
                    if (contentLength <= 0 || contentLength > MAX_BODY_BYTES) {
                        writeResponse(output, 413, """{"error":"Payload size must be between 1 byte and 4 MiB."}""")
                        return
                    }
                    val bodyBytes = readExactBytes(input, contentLength)
                    if (bodyBytes == null) {
                        writeResponse(output, 400, """{"error":"Incomplete request body."}""")
                        return
                    }
                    val body = String(bodyBytes, Charsets.UTF_8)
                    importPayloadConsumer(body)
                        .onSuccess { msg -> writeResponse(output, 200, """{"ok":true,"summary":"${escapeJson(msg)}"}""") }
                        .onFailure { err -> writeResponse(output, 400, """{"error":"${escapeJson(err.message ?: "Import failed")}"}""") }
                }
                else -> writeResponse(output, 404, """{"error":"Unknown sync route."}""")
            }
        }
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var prev = -1
        while (out.size() < MAX_HEADER_LINE_BYTES) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toString(Charsets.UTF_8.name())
            if (b == '\n'.code) {
                val bytes = out.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            out.write(b)
            prev = b
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray? {
        val buf = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(buf, offset, length - offset)
            if (read == -1) return null
            offset += read
        }
        return buf
    }

    private fun writeResponse(output: java.io.OutputStream, statusCode: Int, jsonBody: String) {
        val statusText = when (statusCode) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            410 -> "Gone"
            413 -> "Payload Too Large"
            else -> "Internal Server Error"
        }
        val bodyBytes = jsonBody.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }

    private fun escapeJson(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ")

    companion object {
        const val DEFAULT_TTL_MS = 10 * 60 * 1_000L
        const val MAX_PIN_FAILURES = 5
        const val MAX_BODY_BYTES = 4 * 1024 * 1024
        private const val MAX_HEADER_LINE_BYTES = 8 * 1024

        fun generateSixDigitPin(): String {
            val code = SecureRandom().nextInt(1_000_000)
            return "%06d".format(code)
        }

        fun detectLocalWifiIpv4(): String? = runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (SharedLanSyncProtocol.isLoopbackOrPrivateLanHost(ip)) return ip
                    }
                }
            }
            null
        }.getOrNull()

        fun startForRoomDatabase(context: android.content.Context): Triple<LocalLanSyncServer, String, String> {
            val db = app.rynpace.github.data.local.CoreMetricDatabase.getInstance(context.applicationContext)
            val server = LocalLanSyncServer(
                exportPayloadProvider = {
                    kotlinx.coroutines.runBlocking {
                        val todayKey = app.rynpace.github.data.CoreMetricDomain.todayDateKey()
                        val foods = db.nutritionDao().getFoodLogsByDateOnce(todayKey).mapIndexed { idx, f ->
                            app.rynpace.github.shared.store.SharedFoodLog(
                                id = idx + 1L,
                                name = f.name,
                                mealSlot = f.mealSlot,
                                quantityLabel = "${f.servingGrams.toInt()}g",
                                calories = f.calories.toInt(),
                                proteinG = f.proteinG,
                                carbsG = f.carbsG,
                                fatG = f.fatG,
                                fiberG = f.fiberG,
                            )
                        }
                        val profile = db.nutritionDao().getProfileOnce()
                        val waterMl = db.nutritionDao().getHydrationByDateOnce(todayKey).sumOf { it.amountMl }
                        val steps = db.wellnessDao().getStepsForDateOnce(todayKey)?.steps ?: 0
                        val weights = db.nutritionDao().getAllBiometricsOnce()
                            .asReversed()
                            .mapNotNull { w -> w.weightKg?.let { w.dateKey to it } }
                            .takeLast(30)
                            .mapIndexed { idx, (dk, kg) ->
                                app.rynpace.github.shared.store.SharedWeightLog(
                                    id = idx + 1L,
                                    label = dk,
                                    weightKg = kg,
                                )
                            }
                        val state = app.rynpace.github.shared.store.RynpaceDiaryState(
                            calorieTarget = profile?.calorieTarget ?: 2250,
                            proteinTargetG = profile?.proteinTargetG ?: 165,
                            carbsTargetG = profile?.carbsTargetG ?: 240,
                            fatTargetG = profile?.fatTargetG ?: 70,
                            waterMl = waterMl,
                            stepsToday = steps,
                            foods = foods,
                            weightHistory = weights,
                        )
                        SharedLanSyncProtocol.encodeEnvelope(
                            state = state,
                            deviceName = android.os.Build.MODEL ?: "Android",
                            exportedAtEpochMs = System.currentTimeMillis(),
                        )
                    }
                },
                importPayloadConsumer = { raw ->
                    val env = SharedLanSyncProtocol.decodeEnvelope(raw)
                        .getOrElse { return@LocalLanSyncServer Result.failure(it) }
                    kotlinx.coroutines.runBlocking {
                        val todayKey = app.rynpace.github.data.CoreMetricDomain.todayDateKey()
                        env.diaryState.foods.forEach { f ->
                            db.nutritionDao().insertFoodLog(
                                app.rynpace.github.data.local.FoodLogEntity(
                                    dateKey = todayKey,
                                    mealSlot = f.mealSlot,
                                    name = f.name,
                                    servingGrams = 100.0,
                                    calories = f.calories.toDouble(),
                                    proteinG = f.proteinG,
                                    carbsG = f.carbsG,
                                    fatG = f.fatG,
                                    fiberG = f.fiberG,
                                ),
                            )
                        }
                    }
                    Result.success("Imported ${env.diaryState.foods.size} meal(s) from ${env.deviceName}")
                },
            )
            val (port, pin) = server.start()
            val ip = detectLocalWifiIpv4() ?: "127.0.0.1"
            return Triple(server, "http://$ip:$port", pin)
        }
    }
}
