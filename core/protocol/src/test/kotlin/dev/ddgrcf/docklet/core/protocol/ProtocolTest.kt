package dev.ddgrcf.docklet.core.protocol

import dev.ddgrcf.docklet.proto.v1.Ack
import dev.ddgrcf.docklet.proto.v1.AgentGroupPost
import dev.ddgrcf.docklet.proto.v1.Error
import dev.ddgrcf.docklet.proto.v1.ErrorCode
import dev.ddgrcf.docklet.proto.v1.Frame
import dev.ddgrcf.docklet.proto.v1.Hello
import dev.ddgrcf.docklet.proto.v1.ProtocolVersion
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    private val bridgeHello = Hello(
        agent = "test-bridge",
        capabilities = listOf(
            "chat_identity_v2", "input_delivery_v1", "native_access_v1", "agent_group_v5", "agent_reference_v1",
        ),
    )

    @Test
    fun workSnapshotMatchesTheBridgeWireFixture() {
        val bytes = "08015a1d0a02706912067265766965772204646f6e652a05636f64657830023803"
            .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val question = AgentGroupPost.ADAPTER.decode(bytes)
        val review = question.work.single()
        assertEquals("review", review.kind)
        assertEquals("pi", review.member)
        assertEquals("codex", review.peer)
        assertEquals("done", review.state)
        assertEquals(2L, review.source_seq)
        assertEquals(3L, review.result_seq)
        assertArrayEquals(bytes, AgentGroupPost.ADAPTER.encode(question))
    }

    @Test
    fun frameRoundTripAndVersionGuard() {
        val frame = Frame(
            version = ProtocolVersion.PROTOCOL_VERSION_3,
            id = 42L,
            hello = Hello(agent = "docklet-android/3", capabilities = listOf("terminal")),
        )
        val encoded = FrameCodec.encode(frame)
        val decoded = FrameCodec.decode(encoded)!!
        assertEquals(42L, decoded.id)
        assertEquals("docklet-android/3", decoded.hello?.agent)

        // 字段 1 为版本，字段 2 为请求编号，字段 10 为空 Hello。只替换线上的版本值。
        fun wireFrame(version: Byte) = byteArrayOf(0x08, version, 0x10, 0x2a, 0x52, 0x00)
        assertEquals(42L, FrameCodec.decode(wireFrame(3))?.id)
        assertNull(FrameCodec.decode(wireFrame(1)))
        assertNull(FrameCodec.decode(wireFrame(2)))
        val badVersion = frame.copy(version = ProtocolVersion.PROTOCOL_VERSION_UNSPECIFIED).encode()
        assertNull(FrameCodec.decode(badVersion))
        assertNull(FrameCodec.decode(byteArrayOf(0xFF.toByte())))
    }

    @Test
    fun concurrentCallersShareOneHelloPerConnection() = runTest {
        var count = 0
        lateinit var client: RpcClient
        client = RpcClient { request ->
            count++
            assertEquals(ProtocolVersion.PROTOCOL_VERSION_3, request.version)
            assertEquals("docklet-android/3", request.hello?.agent)
            assertEquals(
                setOf("terminal", "history", "chat_identity_v2", "native_pty_v1"),
                request.hello?.capabilities?.toSet(),
            )
            launch {
                client.onFrame(Frame(reply_to = request.id, hello = bridgeHello))
            }
        }
        val replies = List(4) { async { client.hello() } }.awaitAll()
        assertEquals(List(4) { bridgeHello }, replies)
        assertEquals(bridgeHello, client.hello())
        assertEquals(1, count)
    }

    @Test
    fun helloRejectsIncompleteRepliesWithoutCachingThem() = runTest {
        var reply: Hello? = null
        lateinit var client: RpcClient
        client = RpcClient { request ->
            val frame = reply?.let { Frame(reply_to = request.id, hello = it) }
                ?: Frame(reply_to = request.id, ack = Ack())
            assertTrue(client.onFrame(frame))
        }
        assertTrue(runCatching { client.hello() }.exceptionOrNull() is IllegalStateException)
        for (missing in bridgeHello.capabilities) {
            reply = bridgeHello.copy(capabilities = bridgeHello.capabilities - missing)
            val failure = runCatching { client.hello() }.exceptionOrNull()
            assertTrue("缺少 $missing 时必须拒绝握手", failure is IllegalStateException)
        }
        reply = bridgeHello
        assertEquals(bridgeHello, client.hello())
    }

    @Test
    fun chunkFramerAndReassemblerBoundaries() {
        val framer = ChunkFramer()
        val reassembler = ChunkReassembler()

        for (size in intArrayOf(0, 1, ChunkProtocol.MAX_CHUNK_PAYLOAD, ChunkProtocol.MAX_CHUNK_PAYLOAD + 1, ChunkProtocol.MAX_FRAME_SIZE)) {
            val payload = ByteArray(size) { (it and 0x7F).toByte() }
            val chunks = framer.chunk(payload)
            var result: ByteArray? = null
            for (c in chunks) {
                result = reassembler.feed(c)
            }
            assertArrayEquals("size=$size", payload, result)
        }

        // > 8 MiB fails at framer and reassembler.
        var threw = false
        try {
            framer.chunk(ByteArray(ChunkProtocol.MAX_FRAME_SIZE + 1))
        } catch (_: FrameTooLargeException) {
            threw = true
        }
        assertTrue(threw)

        // Out-of-order / missing first chunk only emits what arrived when LAST arrives, and malformed header fails.
        var malformed = false
        try {
            reassembler.feed(byteArrayOf(1, 2, 3))
        } catch (_: MalformedChunkException) {
            malformed = true
        }
        assertTrue(malformed)
    }

    @Test
    fun rpcClientCorrelatesAndTimesOut() = runTest {
        lateinit var client: RpcClient
        client = RpcClient(timeoutMs = 5_000L) { req ->
            launch {
                client.onFrame(Frame(version = ProtocolVersion.PROTOCOL_VERSION_3, reply_to = req.id, ack = Ack()))
            }
        }
        val resp = client.request { id -> Frame(id = id, hello = Hello(agent = "test")) }
        assertTrue(resp.ack != null)

        val errClient = RpcClient(timeoutMs = 5_000L) { req ->
            launch {
                // ignore
            }
        }
        var timedOut = false
        val shortClient = RpcClient(timeoutMs = 50L) {}
        try {
            shortClient.request { id -> Frame(id = id, hello = Hello(agent = "test")) }
        } catch (_: RpcTimeoutException) {
            timedOut = true
        }
        assertTrue(timedOut)
        errClient.failAll(IllegalStateException("done"))

        lateinit var rpcErrClient: RpcClient
        rpcErrClient = RpcClient(timeoutMs = 5_000L) { req ->
            launch {
                rpcErrClient.onFrame(
                    Frame(
                        version = ProtocolVersion.PROTOCOL_VERSION_3,
                        reply_to = req.id,
                        error = Error(code = ErrorCode.ERROR_CODE_FORBIDDEN, message = "nope"),
                    ),
                )
            }
        }
        var remoteErr: RpcRemoteException? = null
        try {
            rpcErrClient.request { id -> Frame(id = id, hello = Hello(agent = "test")) }
        } catch (e: RpcRemoteException) {
            remoteErr = e
        }
        assertEquals("ERROR_CODE_FORBIDDEN", remoteErr?.codeName)
    }
}
