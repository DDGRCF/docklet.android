package dev.ddgrcf.sidekick.motion

import kotlinx.serialization.json.*
import kotlin.test.*

class DecisionWindowTest {
    private val questions = companionFixture("questions.json").jsonObject
    private val intent = questions.getValue("intent").jsonObject
    private val turns = listOf(DecisionTurn("user", "先等全套通过", pinned = true)) +
        List(212) { DecisionTurn("assistant", "背景$it", it % 3) } +
        DecisionTurn("user", "现在进展如何？")

    private fun messages(request: JsonObject) = request.getValue("state").jsonObject.getValue("turns").jsonArray

    @Test fun mobileOnlyExpandsForRequiredContentWithHostApproval() {
        fun window(required: Int, extended: Boolean) =
            DecisionWindow.mobile(turns, intent, false, false, extended) {
                required + (messages(it).size - 2) * 32
            }
        val normal = assertNotNull(window(1024, true))
        assertEquals(1024, normal.budget)
        assertEquals(2, messages(normal.request).size)
        assertNull(window(1025, false))
        assertNull(DecisionWindow.mobile(turns, intent, false, false) { 1025 })
        val long = assertNotNull(window(1025, true))
        assertEquals(2048, long.budget)
        assertEquals(33, messages(long.request).size)
        val boundary = assertNotNull(window(2048, true))
        assertEquals(listOf(turns.first().text, turns.last().text),
            messages(boundary.request).map { it.jsonObject.getValue("text").jsonPrimitive.content })
        assertNull(window(2049, true))
        assertNull(window(0, true))
        assertNull(DecisionWindow.mobile(turns, intent, true, false, true) { error("不应分词") })
    }

    @Test fun longAndShortWindowsKeepPinnedAndLatestTurns() {
        // 使用可预期的假分词器检查窗口算法。实际长度由桌面预检独立测量。
        for (size in 1..turns.size) {
            val result = DecisionWindow.request(turns, intent, 300 + 32 * size, false, false) {
                assertEquals(intent, it.getValue("questions").jsonObject.getValue("intent"))
                300 + 32 * messages(it).size
            }
            if (size == 1) {
                assertNull(result)
                continue
            }
            val packed = messages(assertNotNull(result))
            assertEquals((turns.take(1) + turns.takeLast(size - 1)).map { it.text },
                packed.map { it.jsonObject.getValue("text").jsonPrimitive.content })
            if (size >= 3) assertEquals(211 % 3, packed[packed.size - 2].jsonObject.getValue("seat").jsonPrimitive.int)
        }
    }

    @Test fun controlFlagsAndInvalidSeatsSkipBeforeTokenization() {
        for (flag in listOf(true, false)) {
            assertNull(DecisionWindow.request(turns, intent, 4096, flag, !flag) { error("不应分词") })
        }
        for (invalid in listOf(DecisionTurn("assistant", "未知", 3), DecisionTurn("tool", "输出"))) {
            assertNull(DecisionWindow.request(turns + invalid, intent, 4096, false, false) { error("不应分词") })
        }
    }
}
