package dev.ddgrcf.docklet

import dev.ddgrcf.docklet.decision.*
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DecisionTokensTest {
    @Test fun bundledMergesMatchTheTrainingWindow() {
        val file = File("../../training/runs/d3-dual/litert-int4/d3.litertlm")
        assumeTrue("需要本地量化的最终权重", file.isFile)
        assertEquals(decisionRelease.bytes, file.length())
        val tokens = DecisionTokens(file)
        val prompt = DecisionPrompt(File("src/test/resources/decision/questions.json").readText(), tokens::fits)
        val me = DecisionMember("codex", "cube_cat", "curious", "idle")
        val group = DecisionInput("group", me, listOf(
            DecisionMember("claude", "pod_arc", "calm", "working"),
            DecisionMember("pi", "head_tv", "social", "idle"),
        ), listOf(
            DecisionTurn("user", "user", "帮我检查一下", listOf("claude", "codex")),
            DecisionTurn("peer", "claude", "通过了")
        ))
        assertEquals(group, prompt.window(group))
        val long = group.copy(turns = List(8) { DecisionTurn("user", "user", "你好🐾".repeat(200)) })
        val short = prompt.window(long)
        assertTrue(short.turns.single().text.endsWith("你好🐾"))
        assertEquals(short, prompt.window(short))
        // 对照固定版本 tokenizer.json，以下中文短句各为 5 个 token。
        val chinese = "今天终于搞定啦！".repeat(24)
        assertTrue(tokens.fits(chinese + "12"))
        assertFalse(tokens.fits(chinese + "123"))
        assertTrue(tokens.fits("1".repeat(122)))
        assertFalse(tokens.fits("1".repeat(123)))
    }
}
