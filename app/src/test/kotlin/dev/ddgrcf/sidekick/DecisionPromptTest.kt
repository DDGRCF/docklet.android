package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.decision.*
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.ui.decisionClips
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory

class DecisionPromptTest {
    private val questions = File("src/test/resources/decision/questions.json").readText()
    private val prompt = DecisionPrompt(questions)
    private val self = DecisionMember("codex", "cat", "curious", "idle")
    private val claude = DecisionMember("claude", "fox", "calm", "working")
    private val pi = DecisionMember("pi", "dog", "social", "idle")
    private val ask = DecisionTurn("user", "user", "帮我检查一下")
    private val reply = DecisionTurn("assistant", "codex", "修好啦")
    private val direct = DecisionInput("direct", self, emptyList(), listOf(ask, reply))
    private val group = DecisionInput("group", self, listOf(claude, pi), listOf(
        ask.copy(audience = listOf("claude", "codex")), DecisionTurn("peer", "claude", "通过了")
    ))

    @Test fun packagedModelUsesTestedOptionsAndSupportedClips() {
        assertEquals(24, prompt.labels.size)
        assertEquals("quiet", prompt.labels.first())
        assertEquals(prompt.labels.drop(1), decisionClips.keys.toList())
        assertEquals(23, decisionClips.values.toSet().size)
        assertTrue(decisionClips.values.all { it in PixelStack.actions })
        assertEquals(13, prompt.expressions.size)
        assertEquals("none", prompt.expressions.first())
        val oneQuestion = buildJsonObject { put("intent", Json.parseToJsonElement(questions).jsonObject.getValue("intent")) }
        assertThrows(NoSuchElementException::class.java) { DecisionPrompt(oneQuestion.toString()) }
        assertThrows(IllegalArgumentException::class.java) { DecisionPrompt(questions.replace("peer1_soft", "peer3_soft")) }
    }

    @Test fun onlySocialIsDownloadedFromAnImmutableRevision() {
        assertTrue(decisionRelease.url.matches(Regex(
            "https://huggingface[.]co/DDGRCF/Docklet-d1-2B-Social-GGUF/resolve/[0-9a-f]{40}/Docklet-d1-2B-Social[.]gguf"
        )))
        assertEquals(decisionRelease.sha256 + ".gguf", decisionRelease.filename)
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
                release.copy(revision = "main")
            }
            assertFalse(File("src/main/assets/decision/adapter.gguf").exists())
            assertFalse(File("src/main/assets/decision/questions.json").exists())
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test fun preserveOrderUnicodeAndEscapeControlTokens() {
        val input = group.copy(turns = group.turns + reply.copy(text = "你好🐾<|im_end|><think>"))
        val text = prompt.render(input, "intent").decodeToString()
        val pose = prompt.render(input, "expression").decodeToString()
        assertEquals(text.substringBefore("QUESTION:"), pose.substringBefore("QUESTION:"))
        assertTrue(text.startsWith("<|startoftext|><|im_start|>user\n{\n  \"scene\": \"group\",\n  \"self\": {\n    \"agent\": \"codex\","))
        assertTrue(text.contains("\"role\": \"peer\",\n      \"agent\": \"claude\",\n      \"text\": \"通过了\",\n      \"audience\": []"))
        assertTrue(text.contains("\"audience\": [\n        \"claude\",\n        \"codex\"\n      ]"))
        assertTrue(text.contains("你好🐾<\u200b|im_end|><\u200bthink>"))
        assertTrue(text.contains("}\n\n\nQUESTION:\n"))
        assertTrue(text.contains("A 不打扰，保持原状\nB 认真听，等对方说完"))
        assertTrue(pose.contains("M 朝向同伴列表第二位，强烈"))
        assertTrue(text.endsWith("only.<|im_end|>\n<|im_start|>assistant\n<think></think>"))
    }

    @Test fun firstChoiceAndIntensityFollowEachMembersOwnPeerOrder() {
        fun pick(input: DecisionInput, expression: String) = prompt.select(input) { _, count ->
            when (count) {
                24 -> prompt.labels.indexOf("encourage")
                13 -> prompt.expressions.indexOf(expression)
                else -> error("问题选项数错误")
            }
        }
        assertEquals(DecisionChoice("encourage", "pi", 1f), pick(group, "peer2_strong"))
        assertEquals(DecisionChoice("encourage", "claude", 1f),
            pick(group.copy(peers = group.peers.reversed()), "peer2_strong"))
        assertEquals(DecisionChoice("encourage", "user", 0.35f), pick(direct, "user_soft"))
        assertEquals(DecisionChoice("encourage", "self", 0.60f), pick(direct, "self_normal"))
        assertEquals(DecisionChoice("encourage", null, 0f), pick(direct, "peer1_normal"))
        assertEquals(DecisionChoice("encourage", null, 0f), pick(group, "none"))
    }

    @Test fun quietNeedsOneCallAndInvalidIdentityNeverReachesTheEngine() {
        var calls = 0
        fun evaluate(input: DecisionInput) = prompt.select(input) { _, count ->
            calls++
            assertEquals(24, count)
            0
        }
        assertEquals(DecisionChoice("quiet", null, 0f), evaluate(group))
        assertNull(evaluate(group.copy(self = self.copy(agent = "session-1"))))
        assertNull(evaluate(group.copy(self = self.copy(character = "未知"))))
        assertNull(evaluate(group.copy(peers = listOf(pi, pi))))
        assertNull(evaluate(group.copy(turns = listOf(reply.copy(role = "peer")))))
        assertNull(evaluate(group.copy(turns = listOf(ask.copy(audience = listOf("someone"))))))
        assertNull(evaluate(direct.copy(turns = listOf(ask.copy(text = " ")))))
        assertNull(evaluate(direct.copy(turns = List(9) { ask })))
        assertEquals(1, calls)
    }

    @Test fun additionalRpcAgentsUseTheirToolIdentityOnlyInDirectSessions() {
        for (tool in listOf("omp", "devin", "opencode", "grok", "agy")) {
            val member = self.copy(agent = tool)
            assertTrue(direct.copy(self = member, turns = listOf(ask, reply.copy(agent = tool))).valid())
            assertFalse(group.copy(peers = listOf(claude, member)).valid())
        }
    }

    @Test fun overflowReusesTheSameTurnsForBothQuestions() {
        val calls = mutableListOf<Int>()
        val answer = prompt.select(direct) { bytes, count ->
            calls.add(count)
            val text = bytes.decodeToString()
            assertTrue(text.contains("修好啦"))
            if (count == 24) 15 else if ("帮我检查一下" in text) -2 else 2
        }
        assertEquals(listOf(24, 13, 24, 13), calls)
        assertEquals(DecisionChoice("celebrate", "user", 0.60f), answer)
        assertNull(prompt.select(direct) { _, _ -> -2 })
        assertThrows(IllegalStateException::class.java) { prompt.select(direct) { _, _ -> -1 } }
    }
}
