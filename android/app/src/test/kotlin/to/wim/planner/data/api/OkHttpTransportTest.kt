package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A connection that drops after a call was sent: what makes something is not sent again silently (audit 2026-12-22, round 9). */
class OkHttpTransportTest {
    private val seen = CopyOnWriteArrayList<String>()
    private val server = ServerSocket(0, 10, InetAddress.getLoopbackAddress())

    init {
        thread(isDaemon = true) {
            runCatching { while (true) server.accept().let { s -> thread(isDaemon = true) { runCatching { serve(s) } } } }
        }
    }

    @After fun close() = server.close()

    /** Answers the first call on the server, and drops the connection at the second one after reading it. */
    private fun serve(socket: Socket) = socket.use {
        val input = it.getInputStream().buffered()
        while (true) {
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) head.append(input.read().also { c -> if (c < 0) return }.toChar())
            val length = Regex("content-length: (\\d+)", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)?.toInt() ?: 0
            repeat(length) { input.read() }
            seen += head.substring(0, head.indexOf(" HTTP"))
            if (seen.size == 2) return
            it.getOutputStream().apply {
                write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\n{}".toByteArray())
                flush()
            }
        }
    }

    private fun url(path: String) = "http://${server.inetAddress.hostAddress}:${server.localPort}/$path"

    private fun second(method: String, path: String): Result<HttpResponse> = runBlocking {
        val http = OkHttpTransport()
        assertEquals(200, http.send("GET", url("first"), emptyMap(), null).code)
        runCatching { http.send(method, url(path), emptyMap(), if (method == "GET") null else "{}") }
    }

    @Test fun `a new page is sent once`() {
        assertTrue(second("POST", "v1/pages").exceptionOrNull() is IOException)
        assertEquals(listOf("GET /first", "POST /v1/pages"), seen)
    }

    @Test fun `a read is sent again`() {
        assertEquals(200, second("POST", "v1/databases/d/query").getOrThrow().code)
        assertEquals(3, seen.size)
    }

    @Test fun `what makes something`() {
        assertTrue(makes("POST", "https://api.notion.com/v1/pages"))
        assertTrue(makes("POST", "https://api.clickup.com/api/v2/list/1/task?x=query"))
        assertFalse(makes("POST", "https://api.notion.com/v1/search"))
        assertFalse(makes("PATCH", "https://api.notion.com/v1/pages/p"))
    }
}
