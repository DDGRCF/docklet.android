package dev.ddgrcf.docklet.data

import dev.ddgrcf.docklet.proto.v1.WebPreviewRequest
import dev.ddgrcf.docklet.proto.v1.WebPreviewResponse
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import okio.ByteString
import okio.ByteString.Companion.toByteString

internal interface WebPreview : Closeable {
    val url: String
    val headers: Map<String, String>
    val expiredCookie: String
    val latencyMs: Long
    val failed: StateFlow<Boolean>
    fun allows(url: String): Boolean
}

private const val CHUNK = 32768
private const val MAX_SOCKETS = 8
private typealias Exchange = suspend (WebPreviewRequest) -> WebPreviewResponse

/** 每个回环客户端独占一个流。RPC 始终绑定开启预览时的加密连接，断线不重放请求。 */
private class RemoteStream(val exchange: Exchange) {
    private val id = previewId()
    private var eof = false
    suspend fun open(port: Int) {
        exchange(WebPreviewRequest(action = "open", stream_id = id, port = port))
    }

    suspend fun write(data: ByteString) {
        exchange(WebPreviewRequest(action = "write", stream_id = id, data_ = data))
    }

    suspend fun read(): ByteString? {
        while (true) {
            currentCoroutineContext().ensureActive()
            val reply = exchange(WebPreviewRequest(action = "read", stream_id = id))
            require(reply.data_.size <= CHUNK && (!reply.eof || reply.data_.size == 0))
            if (reply.eof) {
                eof = true // Bridge 在 EOF 时已回收整个流。
                return null
            }
            if (reply.data_.size > 0) return reply.data_
        }
    }

    suspend fun upload(input: InputStream, size: Int? = null) {
        val buf = ByteArray(CHUNK)
        var left = size
        while (left != 0) {
            val count = input.read(buf, 0, minOf(left ?: CHUNK, CHUNK))
            if (count < 0) {
                if (left != null) throw EOFException()
                return
            }
            write(buf.toByteString(0, count))
            if (left != null) left -= count
        }
    }

    suspend fun release() = withContext(NonCancellable + Dispatchers.IO) {
        if (eof) return@withContext
        // 关闭是幂等操作；即使视图取消，也给 Bridge 一次释放流的机会。
        withTimeoutOrNull(2500) {
            runCatching { exchange(WebPreviewRequest(action = "close", stream_id = id)) }
        }
    }
}

internal class WebPreviewTunnel private constructor(
    private val target: WebPreviewTarget,
    private val exchange: Exchange,
    first: RemoteStream,
    override val latencyMs: Long,
) : WebPreview {
    private val listener = ServerSocket(0, MAX_SOCKETS, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
    private val http = WebPreviewHttp(target, listener.localPort)
    override val url = http.url
    override val headers = http.headers
    override val expiredCookie = http.expiredCookie
    override fun allows(url: String) = http.allows(url)
    override val failed = MutableStateFlow(false)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val clients = ConcurrentHashMap.newKeySet<Socket>()
    private val closed = AtomicBoolean()
    private val initial = AtomicReference<RemoteStream?>(first)

    companion object {
        suspend fun open(target: WebPreviewTarget, exchange: Exchange): WebPreviewTunnel {
            var handle: WebPreviewTunnel? = null
            val first = RemoteStream(exchange)
            try {
                return withContext(Dispatchers.IO) {
                    val started = System.nanoTime()
                    first.open(target.port)
                    val ms = (System.nanoTime() - started) / 1_000_000
                    WebPreviewTunnel(target, exchange, first, ms).also {
                        handle = it
                        it.start()
                    }
                }
            } catch (e: Exception) {
                handle?.close() ?: first.release()
                throw e
            }
        }
    }

    fun watch(disconnected: suspend () -> Unit) {
        scope.launch {
            disconnected()
            failed.value = true
            close()
        }
    }

    private fun start() {
        scope.launch {
            val slots = Semaphore(MAX_SOCKETS)
            try {
                while (isActive) {
                    // 页面会并行请求多个脚本。满载时由监听队列背压，不能丢弃新连接。
                    slots.acquire()
                    val socket = listener.accept()
                    clients.add(socket)
                    launch { serve(socket) }.invokeOnCompletion {
                        clients.remove(socket)
                        runCatching { socket.close() }
                        slots.release()
                    }
                }
            } catch (_: IOException) {
                if (!closed.get()) failed.value = true
            } finally {
                close()
            }
        }
    }

    private suspend fun serve(socket: Socket) {
        var error = "403 Forbidden"
        var sent = false
        try {
            socket.soTimeout = 10_000
            socket.tcpNoDelay = true
            val input = socket.getInputStream().buffered()
            val output = socket.getOutputStream()
            // soTimeout 只约束单次读取，还要限制未认证客户端占用槽位的总时间。
            val deadline = scope.launch {
                delay(10_000)
                runCatching { socket.close() }
            }
            val request = try { http.request(input) } finally { deadline.cancel() }
            error = "502 Bad Gateway"
            val ready = initial.getAndSet(null)
            val stream = ready ?: RemoteStream(exchange)
            try {
                if (ready == null) stream.open(target.port)
                stream.write(request.head)
                stream.upload(input, request.size)
                val response = withTimeout(30_000) { http.response(request, stream::read) }
                sent = true
                response.head.write(output)
                response.remainder.write(output)
                if (response.upgraded) {
                    socket.soTimeout = 0
                    duplex(socket, input, output, stream)
                } else {
                    while (true) (stream.read() ?: break).write(output)
                }
            } finally {
                stream.release()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (!sent) runCatching {
                socket.getOutputStream().write(
                    "HTTP/1.1 $error\r\nX-Docklet-Preview-Error: 1\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(),
                )
            }
        }
    }

    // 升级完成之前绝不透传客户端后续字节。任一方向结束都唤醒另一侧的阻塞读取。
    private suspend fun duplex(socket: Socket, input: InputStream, output: OutputStream, stream: RemoteStream) =
        coroutineScope {
            val writer = launch {
                try {
                    stream.upload(input)
                } finally {
                    socket.close()
                    this@coroutineScope.cancel()
                }
            }
            try {
                while (true) (stream.read() ?: break).write(output)
            } finally {
                socket.close()
                writer.cancel()
            }
        }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { listener.close() }
        clients.forEach { runCatching { it.close() } }
        initial.getAndSet(null)?.let { unused ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) { unused.release() }
        }
        scope.cancel()
    }
}
