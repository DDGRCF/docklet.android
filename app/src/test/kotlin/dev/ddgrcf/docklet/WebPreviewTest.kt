package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.data.WebPreviewTarget
import dev.ddgrcf.docklet.data.WebPreviewTunnel
import dev.ddgrcf.docklet.proto.v1.WebPreviewRequest
import dev.ddgrcf.docklet.proto.v1.WebPreviewResponse
import java.io.IOException
import java.net.Socket
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.*
import org.junit.Test

class WebPreviewTest {
    private val target = requireNotNull(WebPreviewTarget.parse("http://localhost:5173/app?q=%23#tab"))

    @Test fun strictLoopbackOnly() {
        assertEquals(5173, target.port)
        assertEquals("http://127.0.0.1:1024/", WebPreviewTarget.parse("http://127.0.0.1:1024")?.url)
        listOf(
            "https://localhost:5173", "http://localhost:80", "http://localhost:65536",
            "http://localhost", "http://localhost:1234@evil.org", "http://evil@localhost:5173",
            "http://localhost.evil:5173", "http://127.1:5173", "http://[::1]:5173",
            "http://localhost:5173\\@evil", "http://localhost:5173//evil.org", "file:///tmp/foo",
        ).forEach { assertNull(it, WebPreviewTarget.parse(it)) }
    }

    // 对端按流返回分片，真实客户端只访问测试创建的回环监听端口。
    private class Peer {
        val live = ConcurrentHashMap<String, Channel<WebPreviewResponse>>()
        val writes = ConcurrentLinkedQueue<String>()
        val opens = ConcurrentLinkedQueue<Int>()
        val reject = AtomicBoolean(false)
        suspend fun request(req: WebPreviewRequest): WebPreviewResponse {
            val id = req.stream_id
            require(id.matches(Regex("[a-f0-9]{32}")))
            when (req.action) {
                "open" -> {
                    if (reject.get()) throw IOException()
                    opens.add(req.port)
                    check(live.putIfAbsent(id, Channel(8)) == null)
                }
                "close" -> live.remove(id)?.close()
                "read" -> return live.getValue(id).receive().also { if (it.eof) live.remove(id) }
                "write" -> {
                    check(req.data_.size in 1..32768)
                    val s = req.data_.utf8()
                    writes.add(s)
                    val q = live.getValue(id)
                    suspend fun send(value: String) = q.send(WebPreviewResponse(data_ = value.encodeUtf8()))
                    when {
                        s.startsWith("GET /ws ") -> send("HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\nUpgrade: websocket\r\n\r\n")
                        s == "frame" -> send("echo!")
                        s.startsWith("GET /bad ") -> send("HTTP/1.1 302 Found\r\nLocation: http://example.org/\r\n\r\n")
                        s.startsWith("POST ") -> Unit
                        else -> {
                            send("HTTP/1.1 200 OK\r\nContent-Len")
                            send("gth: 2\r\nSet-Cookie: secret=hidden\r\nConnection: keep-alive\r\n\r\nOK")
                            q.send(WebPreviewResponse(eof = true))
                        }
                    }
                }
            }
            return WebPreviewResponse()
        }
    }

    @Test fun authenticatedHttpAndSocketUpgrade() = runBlocking {
        val peer = Peer()
        WebPreviewTunnel.open(target, peer::request).use { preview ->
            val uri = URI(preview.url)
            assertEquals("/app?q=%23#tab", preview.url.substringAfter(uri.authority))
            assertTrue(preview.allows("http://${uri.authority}/assets/logo.svg"))
            assertFalse(preview.allows("https://${uri.authority}/"))
            assertFalse(preview.allows("http://${uri.authority}@example.org/"))
            assertFalse(preview.allows("http://127.0.0.1/"))
            val bootstrap = preview.headers.entries.single().let { "${it.key}: ${it.value}\r\n" }
            fun connect(line: String, headers: String, body: String = "") = Socket(uri.host, uri.port).apply {
                soTimeout = 3000
                getOutputStream().write(("$line HTTP/1.1\r\nHost: ${uri.authority}\r\n$headers\r\n$body").toByteArray())
            }
            fun fetch(path: String, headers: String) = connect("GET $path", headers).use { it.getInputStream().bufferedReader().readText() }
            assertTrue(fetch("/", "").startsWith("HTTP/1.1 403"))
            assertTrue(fetch("/", bootstrap + "Origin: http://other.test\r\n").startsWith("HTTP/1.1 403"))
            assertTrue(fetch("/", bootstrap + "Host: localhost\r\n").startsWith("HTTP/1.1 403"))
            assertTrue(fetch("/", bootstrap + "Transfer-Encoding: chunked\r\nContent-Length: 2\r\n").startsWith("HTTP/1.1 403"))
            assertTrue(fetch("/", bootstrap + "Sec-Fetch-Site: cross-site\r\n").startsWith("HTTP/1.1 403"))
            assertTrue(peer.writes.isEmpty())
            val response = fetch("/app?q=%23", bootstrap)
            assertTrue(response.endsWith("\r\n\r\nOK"))
            assertTrue(response.contains("Content-Security-Policy:"))
            assertTrue(response.contains("Referrer-Policy: same-origin"))
            assertTrue(response.contains("HttpOnly"))
            assertFalse(response.contains("secret=hidden"))
            val cookie = response.substringAfter("Set-Cookie: ").substringBefore(';')
            val auth = "Cookie: $cookie\r\nOrigin: http://${uri.authority}\r\n"
            assertTrue(fetch("/style.css", auth).endsWith("OK"))
            connect("POST /api", auth + "Content-Length: 3\r\n", "abc").use {
                assertTrue(it.getInputStream().bufferedReader().readText().endsWith("OK"))
            }
            assertTrue(peer.writes.contains("abc"))
            assertTrue(fetch("/bad", auth).startsWith("HTTP/1.1 502"))
            connect("GET /ws", auth + "Connection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Key: aGVsbG93b3JsZDEyMzQ1Ng==\r\nSec-WebSocket-Version: 13\r\n").use {
                val reader = it.getInputStream().bufferedReader()
                assertTrue(reader.readLine().contains("101"))
                while (!reader.readLine().isNullOrEmpty()) Unit
                it.getOutputStream().write("frame".toByteArray())
                assertEquals("echo!", buildString { repeat(5) { append(reader.read().toChar()) } })
            }
            assertTrue(peer.writes.first().contains("Host: localhost:5173\r\n"))
            assertTrue(peer.writes.any { it.contains("Origin: http://localhost:5173\r\n") })
            assertFalse(peer.writes.any { it.contains(cookie) || it.contains(preview.headers.values.single()) })
            assertTrue(peer.opens.all { it == 5173 })
        }
        withTimeout(3000) { while (peer.live.isNotEmpty()) delay(10) }
    }

    @Test fun deniedPortDoesNotExposeAListener() {
        val peer = Peer()
        peer.reject.set(true)
        assertThrows(IOException::class.java) { runBlocking { WebPreviewTunnel.open(target, peer::request) } }
        assertTrue(peer.live.isEmpty())
    }

    @Test fun parallelResourcesQueueAndOldAuthorityIsRejected() = runBlocking {
        val peer = Peer()
        val old = WebPreviewTunnel.open(target, peer::request).use { it.headers.values.single() }
        WebPreviewTunnel.open(target, peer::request).use { preview ->
            val uri = URI(preview.url)
            fun fetch(token: String): String = Socket(uri.host, uri.port).use {
                it.soTimeout = 5000
                it.getOutputStream().write(("GET /app.js HTTP/1.1\r\nHost: ${uri.authority}\r\n" +
                    "X-Docklet-Preview: $token\r\n\r\n").toByteArray())
                it.getInputStream().bufferedReader().readText()
            }
            assertTrue(fetch(old).startsWith("HTTP/1.1 403"))
            val loads = List(12) { async(Dispatchers.IO) { fetch(preview.headers.values.single()) } }
            assertTrue(loads.awaitAll().all { it.endsWith("\r\n\r\nOK") })
            assertEquals(12, peer.writes.size)
            preview.watch { }
            withTimeout(3000) { while (!preview.failed.value) delay(10) }
        }
        withTimeout(3000) { while (peer.live.isNotEmpty()) delay(10) }
    }

    @Test fun closeReleasesUnusedPreviewAndPort() = runBlocking {
        val peer = Peer()
        val preview = WebPreviewTunnel.open(target, peer::request)
        val uri = URI(preview.url)
        preview.close()
        preview.close()
        withTimeout(3000) { while (peer.live.isNotEmpty()) delay(10) }
        assertThrows(IOException::class.java) { Socket(uri.host, uri.port).close() }
        Unit
    }
}
