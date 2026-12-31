package app.rynpace.github.data.ai

import app.rynpace.github.data.network.IntegrationTransportPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** One initialized MCP session per operation, shared across all pages of a listing. */
class ExternalMcpClient(
    httpClient: OkHttpClient = IntegrationTransportPolicy.newAuthenticatedClient(
        connectTimeoutSec = 15, readTimeoutSec = 45, writeTimeoutSec = 30
    ),
    private val allowLocalCleartext: Boolean = true
) {
    private val http = IntegrationTransportPolicy.hardenAuthenticatedClient(httpClient)
        .newBuilder().retryOnConnectionFailure(false).build()
    private val ids = AtomicInteger(1)

    private class Session(val url: String, val token: String) {
        var id: String? = null
        var version: String? = null
    }

    private suspend fun initialize(server: ExternalMcpServerConfig): Session {
        val url = IntegrationTransportPolicy.validateHttpEndpoint(
            server.endpointUrl, IntegrationTransportPolicy.EndpointKind.EXTERNAL_MCP_SERVER,
            allowLocalCleartext = allowLocalCleartext
        ).getOrThrow()
        val session = Session(url, server.authToken)
        val versions = listOf("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")
        val init = rpc(session, "initialize", JSONObject()
            .put("protocolVersion", versions.first())
            .put("capabilities", JSONObject())
            .put("clientInfo", JSONObject().put("name", "Rynpace").put("version", "3.0")))
        val version = init.getString("protocolVersion")
        check(version in versions && init.optJSONObject("capabilities")?.optJSONObject("tools") != null) {
            "The MCP server did not negotiate compatible tool support."
        }
        session.version = version
        rpc(session, "notifications/initialized", JSONObject(), notification = true)
        return session
    }

    suspend fun discoverTools(server: ExternalMcpServerConfig): Result<List<McpToolDefinition>> = attempt {
        val session = initialize(server)
        val tools = linkedMapOf<String, McpToolDefinition>()
        val cursors = mutableSetOf<String>()
        var cursor: String? = null
        var count = 0
        do {
            currentCoroutineContext().ensureActive()
            check(cursors.size < 100) { "Incomplete MCP listing. Too many pages." }
            val params = JSONObject()
            cursor?.let { params.put("cursor", it) }
            val page = try {
                rpc(session, "tools/list", params)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IOException("MCP listing incomplete. Refresh the tools before using them.", e)
            }
            val rows = page.getJSONArray("tools")
            count += rows.length()
            check(count <= 2000) { "Incomplete MCP listing. Too many tools." }
            for (i in 0 until rows.length()) {
                val tool = rows.getJSONObject(i)
                val name = tool.getString("name").trim()
                require(name.isNotEmpty()) { "Invalid MCP tool name." }
                tools.getOrPut(name) {
                    McpToolDefinition(
                        name = name, description = tool.optString("description", ""),
                        inputSchemaJson = tool.optJSONObject("inputSchema")?.toString() ?: "{}",
                        serverId = server.id, serverName = server.name
                    )
                }
            }
            cursor = if (page.isNull("nextCursor")) null else {
                val next = page.get("nextCursor")
                check(next is String && next.isNotEmpty() && cursors.add(next)) {
                    "Incomplete MCP listing. Invalid or repeated page cursor."
                }
                next
            }
        } while (cursor != null)
        tools.values.toList()
    }

    suspend fun callTool(
        server: ExternalMcpServerConfig, toolName: String, arguments: JSONObject
    ): Result<String> = attempt {
        val session = initialize(server)
        val result = try {
            rpc(session, "tools/call", JSONObject().put("name", toolName).put("arguments", arguments))
        } catch (e: CancellationException) {
            throw e
        } catch (e: RpcError) {
            throw e
        } catch (e: Exception) {
            throw IOException(UNCONFIRMED, e)
        }
        val content = result.optJSONArray("content")
        val text = buildList {
            for (i in 0 until (content?.length() ?: 0)) {
                val part = content!!.optJSONObject(i)
                if (part?.optString("type") == "text" && !part.isNull("text")) {
                    add(part.optString("text", ""))
                }
            }
        }
        if (result.optBoolean("isError")) {
            val detail = text.joinToString("\n").trim().take(240)
            val msg = if (detail.isNotBlank()) "The MCP tool reported an error: $detail" else "The MCP tool reported an error."
            throw RpcError(msg)
        }
        check(!result.has("isError") || result.opt("isError") is Boolean) { UNCONFIRMED }
        check(content != null || result.optJSONObject("structuredContent") != null) { UNCONFIRMED }
        text.joinToString("\n").ifBlank { result.toString() }
    }

    private suspend fun <T> attempt(action: suspend () -> T): Result<T> = try {
        Result.success(action())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private class RpcError(message: String) : IOException(message)

    private suspend fun rpc(
        session: Session, method: String, params: JSONObject, notification: Boolean = false
    ): JSONObject {
        currentCoroutineContext().ensureActive()
        val id = if (notification) null else ids.getAndIncrement()
        val payload = JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params)
        if (id != null) payload.put("id", id)
        val bytes = payload.toString().toByteArray()
        val request = Request.Builder().url(session.url)
            .header("Accept", "application/json, text/event-stream")
            .apply {
                if (session.token.isNotBlank()) header("Authorization", "Bearer ${session.token}")
                session.id?.let { header("Mcp-Session-Id", it) }
                session.version?.let { header("MCP-Protocol-Version", it) }
            }
            .post(object : RequestBody() {
                override fun contentType() = "application/json; charset=utf-8".toMediaType()
                override fun contentLength() = bytes.size.toLong()
                override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
                override fun isOneShot() = true
            }).build()

        return suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            check(it.isSuccessful) { "MCP HTTP request failed (${it.code})." }
                            if (notification) return@use JSONObject()
                            check(it.code != 202) { UNCONFIRMED }
                            val envelope = readResponse(it, requireNotNull(id))
                            check(envelope.optString("jsonrpc") == "2.0" && envelope.opt("id") == id) {
                                "MCP response does not match the request."
                            }
                            if (envelope.has("error")) {
                                val errObj = envelope.optJSONObject("error")
                                val errMsg = errObj?.optString("message")?.trim()?.take(240).orEmpty()
                                val detail = if (errMsg.isNotBlank()) "MCP rejected the request: $errMsg" else "MCP rejected the request."
                                throw RpcError(detail)
                            }
                            if (method == "initialize") session.id = it.header("Mcp-Session-Id")
                            envelope.getJSONObject("result")
                        }
                    }
                    continuation.resumeWith(result)
                }
            })
        }
    }

    private fun readResponse(response: Response, id: Int): JSONObject {
        val source = requireNotNull(response.body).source()
        if (response.header("Content-Type")?.startsWith("text/event-stream", true) != true) {
            check(!source.request(MAX_RESPONSE + 1)) { "MCP response too large." }
            val raw = source.readUtf8().trim()
            if (!raw.startsWith("data:")) return JSONObject(raw)
            return raw.lineSequence().filter { it.startsWith("data:") }
                .map { JSONObject(it.substringAfter(':').trim()) }.first { it.opt("id") == id }
        }
        var remaining = MAX_RESPONSE
        val event = StringBuilder()
        while (remaining > 0 && !source.exhausted()) {
            val newlineIdx = source.indexOf('\n'.code.toByte(), 0L, remaining)
            val line = if (newlineIdx >= 0L) {
                source.readUtf8LineStrict(remaining)
            } else {
                check(!source.request(remaining + 1)) { "MCP response too large." }
                source.readUtf8().trimEnd('\r')
            }
            remaining -= line.toByteArray().size + 1L
            if (line.startsWith("data:")) event.appendLine(line.substringAfter(':').trimStart())
            if (line.isEmpty() && event.isNotEmpty()) {
                val item = JSONObject(event.toString())
                if (item.opt("id") == id) return item
                event.clear()
            }
            if (newlineIdx < 0L) break
        }
        // Flush any final SSE event if stream closed at EOF without a trailing blank line.
        if (event.isNotEmpty()) {
            val item = runCatching { JSONObject(event.toString()) }.getOrNull()
            if (item != null && item.opt("id") == id) return item
        }
        error("Missing MCP response.")
    }

    private companion object {
        const val MAX_RESPONSE = 4L * 1024 * 1024
        const val UNCONFIRMED = "MCP result unconfirmed. Check the destination before trying again."
    }
}
