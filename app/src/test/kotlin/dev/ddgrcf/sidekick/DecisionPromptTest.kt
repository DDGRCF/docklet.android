package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.decision.*
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.ui.decisionClips
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory

class DecisionPromptTest {
    private val questions = File("src/test/resources/decision/questions.json").readText()
    private val prompt = DecisionPrompt
    private val self = DecisionMember("codex", "cat", "curious", "idle")
    private val claude = DecisionMember("claude", "fox", "calm", "working")
    private val pi = DecisionMember("pi", "dog", "social", "idle")
    private val ask = DecisionTurn("user", "user", "帮我检查一下")
    private val reply = DecisionTurn("assistant", "codex", "修好啦")
    private val direct = DecisionInput("direct", self, emptyList(), listOf(ask, reply))
    private val group = DecisionInput("group", self, listOf(claude, pi), listOf(
        ask.copy(audience = listOf("claude", "codex")), DecisionTurn("peer", "claude", "通过了")
    ))

    @Test fun automaticBackendRetriesOnceAndRemembersTheFailure() = runBlocking {
        val attempts = mutableListOf<DecisionBackend>()
        var unavailable = false
        repeat(2) {
            val result = DecisionBackend.AUTO.runWithBackend(unavailable, { unavailable = true }) {
                attempts.add(it)
                if (it == DecisionBackend.GPU) error("GPU unavailable")
                "ok"
            }
            assertEquals("ok", result)
        }
        assertEquals(listOf(DecisionBackend.GPU, DecisionBackend.CPU, DecisionBackend.CPU), attempts)
    }

    @Test fun explicitBackendNeverSwitchesAndCancellationDoesNotRetry() {
        for (option in listOf(DecisionBackend.CPU, DecisionBackend.GPU)) {
            assertThrows(IllegalStateException::class.java) {
                runBlocking {
                    option.runWithBackend(true, { fail() }) { assertEquals(option, it); error("failed") }
                }
            }
        }
        assertThrows(kotlinx.coroutines.CancellationException::class.java) {
            runBlocking {
                DecisionBackend.AUTO.runWithBackend(false, { fail() }) {
                    assertEquals(DecisionBackend.GPU, it)
                    throw kotlinx.coroutines.CancellationException()
                }
            }
        }
    }

    @Test fun packagedModelUsesTestedOptionsAndSupportedClips() {
        assertEquals(24, prompt.labels.size)
        assertEquals("quiet", prompt.labels.first())
        assertEquals(prompt.labels.drop(1), decisionClips.keys.toList())
        assertEquals(23, decisionClips.values.toSet().size)
        assertTrue(decisionClips.values.all { it in PixelStack.actions })
        assertEquals(Json.parseToJsonElement(questions).jsonObject.getValue("intent").jsonObject
            .getValue("criteria").jsonObject.keys.toList(), prompt.labels)
    }

    @Test fun onlyOnePinnedLiteRtRelease() {
        assertTrue(decisionRelease.url.endsWith("/resolve/${decisionRelease.revision}/social.litertlm"))
        assertEquals(decisionRelease.url.substringAfter(".co/"), decisionRelease.mirror.substringAfter(".com/"))
        assertEquals(decisionRelease.sha256 + ".litertlm", decisionRelease.filename)
        assertThrows(IllegalArgumentException::class.java) { decisionRelease.copy(revision = "main") }
    }

    @Test fun releasePinsDigestAndDoesNotResumeAnyOtherModel() = runBlocking {
        val folder = createTempDirectory("companion-release-").toFile()
        try {
            val data = "new model".toByteArray()
            val hash = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
            val release = decisionRelease.copy(bytes = data.size.toLong(), sha256 = hash)
            val files = DecisionFiles(folder, release)
            val previous = DecisionFiles(folder, release.copy(sha256 = "1".repeat(64)))
            previous.model.writeText("old model")
            previous.partial.writeBytes(data)
            previous.enabled.createNewFile()
            assertFalse(files.installed)
            assertFalse(files.enabled.exists())
            assertFalse(files.partial.exists())
            assertFalse(files.verify(previous.model))
            files.importing.writeBytes(data)
            assertTrue(files.verify(files.importing))
            assertThrows(IllegalArgumentException::class.java) {
                release.copy(sha256 = "main")
            }
            assertFalse(File("src/main/assets/decision/adapter.gguf").exists())
            assertFalse(File("src/main/assets/decision/questions.json").exists())
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun promptMatchesPythonTrainingFeatures() {
        fun hash(input: DecisionInput) = MessageDigest.getInstance("SHA-256")
            .digest(prompt.render(input).encodeToByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals("0ffddeb09ca2af9212af2525dcbd21a3ce7b74e870213184dba1ccd1e85ec243", hash(direct))
        assertEquals("ec534c3b62610fb7fe48905cfd50837a0b6c5945a52db16aae32b5b4b6e92588", hash(group))
        val long = direct.copy(turns = List(8) { ask.copy(text = "你好🐾".repeat(200)) })
        assertEquals(1019, prompt.render(long).length)
        assertEquals('\ue000', prompt.render(long).last())
    }

    @Test fun firstChoiceAndIntensityFollowEachMembersOwnPeerOrder() {
        fun pick(input: DecisionInput, pose: Int) =
            prompt.decode(input, (0xe001 + 12 * 12 + pose).toChar().toString())
        assertEquals(DecisionChoice("encourage", "pi", 1f), pick(group, 11))
        assertEquals(DecisionChoice("encourage", "claude", 1f), pick(group.copy(peers = group.peers.reversed()), 11))
        assertEquals(DecisionChoice("encourage", "user", 0.35f), pick(direct, 0))
        assertEquals(DecisionChoice("encourage", "self", 0.60f), pick(direct, 4))
        assertEquals(DecisionChoice("encourage", null, 0f), pick(direct, 7))
        assertEquals(DecisionChoice("quiet", null, 0f), prompt.decode(group, "\ue001"))
        assertThrows(IllegalArgumentException::class.java) { prompt.decode(group, "invalid") }
        assertThrows(IllegalArgumentException::class.java) { prompt.decode(group, "a") }
    }

    @Test fun invalidIdentityNeverReachesTheEngine() {
        fun evaluate(input: DecisionInput) = input.takeIf { it.valid() }?.let { prompt.render(it) }
        assertNull(evaluate(group.copy(self = self.copy(agent = "session-1"))))
        assertNull(evaluate(group.copy(self = self.copy(character = "未知"))))
        assertNull(evaluate(group.copy(peers = listOf(pi, pi))))
        assertNull(evaluate(group.copy(turns = listOf(reply.copy(role = "peer")))))
        assertNull(evaluate(group.copy(turns = listOf(ask.copy(audience = listOf("someone"))))))
        assertNull(evaluate(direct.copy(turns = listOf(ask.copy(text = " ")))))
        assertNull(evaluate(direct.copy(turns = List(9) { ask })))
    }

    @Test fun additionalRpcAgentsUseTheirToolIdentityOnlyInDirectSessions() {
        for (tool in listOf("omp", "devin", "opencode", "grok", "agy")) {
            val member = self.copy(agent = tool)
            assertTrue(direct.copy(self = member, turns = listOf(ask, reply.copy(agent = tool))).valid())
            assertFalse(group.copy(peers = listOf(claude, member)).valid())
        }
    }

}
