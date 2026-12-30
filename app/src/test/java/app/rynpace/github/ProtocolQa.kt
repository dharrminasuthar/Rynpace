package app.rynpace.github

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.ai.*
import app.rynpace.github.data.platform.BackupRestoreManager
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProtocolQa {
    // No network I/O. The interceptor answers every request, including initialization.
    private val server=ExternalMcpServerConfig("qa","Offline fixture","http://127.0.0.1:8787/mcp")
    private val methods=mutableListOf<String>()
    private fun client(strict:Boolean=false,mode:String="normal"):ExternalMcpClient {
        val fake=OkHttpClient.Builder().addInterceptor { chain ->
            val req=chain.request()
            val buffer=Buffer()
            req.body!!.writeTo(buffer)
            val payload=JSONObject(buffer.readUtf8())
            val method=payload.getString("method")
            methods+=method
            if (method != "initialize") {
                check(req.header("Mcp-Session-Id") == "demo")
                check(req.header("MCP-Protocol-Version") == "2025-03-26")
            }
            val id=payload.optInt("id")
            val body=JSONObject().put("jsonrpc","2.0").put("id",id)
            var status=200
            when(method) {
                "initialize" -> body.put("result",JSONObject("""{"protocolVersion":"2025-03-26","capabilities":{"tools":{}},"serverInfo":{"name":"demo","version":"1"}}"""))
                "notifications/initialized" -> status=202
                "tools/list" -> {
                    val page2=payload.optJSONObject("params")?.optString("cursor")=="second"
                    val data=JSONObject().put("tools",JSONArray().put(JSONObject().put("name",if(page2) "read_steps" else "read_meals")
                        .put("inputSchema",JSONObject().put("type","object"))))
                    if(!page2) data.put("nextCursor","second")
                    body.put("result",data)
                }
                "tools/call" -> {
                    if(strict && "notifications/initialized" !in methods) body.put("error",JSONObject().put("code",-32002).put("message","Not initialized"))
                    else if(mode=="empty") status=202
                    else body.put("result",JSONObject().put("isError",mode=="error").put("content",
                        JSONArray().put(JSONObject().put("type","text").put("text","demo result"))))
                }
                else -> error("Unexpected operation")
            }
            if (method == "initialize" && mode == "initError") status = 400
            if (method == "notifications/initialized" && mode == "notificationError") status = 400
            if (method == "tools/call") when (mode) {
                "badId" -> body.put("id", id + 1)
                "missingResult" -> body.remove("result")
                "emptyResult" -> body.put("result", JSONObject())
                "structured" -> body.put("result", JSONObject().put("structuredContent", JSONObject().put("steps", 3)))
            }
            if (method == "tools/list") {
                val data = body.getJSONObject("result")
                if (mode == "cycle") data.put("nextCursor", "second")
                if (mode == "single") data.remove("nextCursor")
                if (mode == "duplicate") data.getJSONArray("tools").getJSONObject(0).put("name", "read_meals")
                if (mode == "emptyPage" && data.has("nextCursor")) data.put("tools", JSONArray())
                if (mode == "pageError" && !data.has("nextCursor")) status = 500
            }
            val packet = when {
                status == 202 -> ""
                mode == "stream" -> "data: $body\n\n"
                else -> body.toString()
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .header("Content-Type", if (mode == "stream") "text/event-stream" else "application/json")
                .header("Mcp-Session-Id","demo").body(packet.toResponseBody()).build()
        }.build()
        return ExternalMcpClient(fake)
    }
    @Test fun pagedDiscoveryReturnsBothTools():Unit=runBlocking {
        val result=client().discoverTools(server).getOrThrow().map { it.name }
        println("CHECK discovery=$methods tools=$result")
        assertEquals(listOf("read_meals","read_steps"),result)
    }
    @Test fun callNegotiatesFreshSession():Unit=runBlocking {
        val result=client(true).callTool(server,"read_steps",JSONObject())
        println("CHECK strict=$methods result=$result")
        assertEquals("demo result",result.getOrThrow())
    }
    @Test fun emptyAcknowledgementIsNotACompletedToolResult():Unit=runBlocking {
        val result=client(mode="empty").callTool(server,"read_steps",JSONObject())
        println("CHECK accepted only=$result")
        assertFalse(result.isSuccess)
    }
    @Test fun explicitErrorsAndNormalResultsAreDistinct():Unit=runBlocking {
        assertTrue(client(mode="error").callTool(server,"read_steps",JSONObject()).isFailure)
        assertEquals("demo result",client().callTool(server,"read_steps",JSONObject()).getOrThrow())
    }
    @Test fun requireMatchingResultAndNeverReplayAnUnconfirmedCall(): Unit = runBlocking {
        for (mode in listOf("empty", "missingResult", "emptyResult", "badId")) {
            methods.clear()
            val result = client(mode = mode).callTool(server, "write_steps", JSONObject())
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("unconfirmed"))
            assertEquals(listOf("initialize", "notifications/initialized", "tools/call"), methods)
        }
        val data = client(mode = "structured").callTool(server, "read_steps", JSONObject()).getOrThrow()
        assertEquals(3, JSONObject(data).getJSONObject("structuredContent").getInt("steps"))
        assertEquals("demo result", client(mode = "stream").callTool(server, "read_steps", JSONObject()).getOrThrow())
    }

    @Test fun handshakeFailurePreventsExecution(): Unit = runBlocking {
        for (mode in listOf("initError", "notificationError")) {
            methods.clear()
            assertTrue(client(mode = mode).callTool(server, "write_steps", JSONObject()).isFailure)
            assertFalse(methods.contains("tools/call"))
        }
    }

    @Test fun pagesStopOnErrorAndDeduplicateInFirstSeenOrder(): Unit = runBlocking {
        for (mode in listOf("cycle", "pageError")) {
            methods.clear()
            assertTrue(client(mode = mode).discoverTools(server).isFailure)
            assertEquals(2, methods.count { it == "tools/list" })
        }
        for (mode in listOf("single", "duplicate", "emptyPage")) {
            methods.clear()
            val tools = client(mode = mode).discoverTools(server).getOrThrow()
            assertEquals(if (mode == "emptyPage") "read_steps" else "read_meals", tools.single().name)
            assertEquals(if (mode == "single") 1 else 2, methods.count { it == "tools/list" })
        }
    }

    @Test fun canceledReadStopsBeforeRequestingMoreChunks():Unit=runBlocking {
        val resolver=ApplicationProvider.getApplicationContext<Context>().contentResolver
        val uri=Uri.parse("content://example.test/fixture")
        val started=CountDownLatch(1)
        val release=CountDownLatch(1)
        val chunks=AtomicInteger()
        var closed = false
        val stream=object:InputStream(){
            override fun close() { closed = true }
            override fun read():Int=error("Expected buffered reads")
            override fun read(bytes:ByteArray,off:Int,len:Int):Int {
                if(chunks.get()>=64) return -1
                val now=chunks.incrementAndGet()
                if(now==1){
                    started.countDown()
                    check(release.await(10, TimeUnit.SECONDS))
                }
                val count=minOf(512,len)
                bytes.fill(65.toByte(),off,off+count)
                return count
            }
        }
        Shadows.shadowOf(resolver).registerInputStream(uri,stream)
        val task=async(Dispatchers.IO) { BackupRestoreManager.readDocumentTextOffMain(resolver,uri) }
        assertTrue(started.await(10, TimeUnit.SECONDS))
        task.cancel()
        release.countDown()
        task.join()
        assertTrue(task.isCancelled)
        println("CHECK cancel requested at chunk 1. Total chunks="+chunks.get())
        assertEquals(1,chunks.get())
        assertTrue(closed)
    }
}
