package dev.ddgrcf.sidekick.motion

import kotlinx.serialization.json.*

/** 宿主提供同一会话中按时间排列的可见消息。seat 是本轮匿名席位，不是成员 ID。 */
data class DecisionTurn(
    val role: String, val text: String, val seat: Int? = null,
    val pinned: Boolean = false,
)

/** 只保留仍有效的约束、被引用的消息和最近一段。硬性静默在推理前生效。 */
object DecisionWindow {
    data class Window(val request: JsonObject, val budget: Int)

    /**
     * 默认用 1,024。只有末句和必需消息本身放不下、且宿主允许时才升到 2,048。
     * 可选历史不能触发扩容。返回的预算供宿主选择可容纳整个请求的引擎。
     */
    fun mobile(
        turns: List<DecisionTurn>, intent: JsonObject, quiet: Boolean, reduced: Boolean,
        allowExtended: Boolean = false, tokens: (JsonObject) -> Int,
    ): Window? = pack(turns, intent, quiet, reduced, tokens) { required ->
        if (allowExtended && required > 1024) 2048 else 1024
    }

    /**
     * tokens 必须用引擎实际的 System One 渲染器和分词器计算整份请求的长度，
     * 包含问题和可选项。返回空表示本次跳过，不能截掉末句或仍有效的约束。
     */
    fun request(
        turns: List<DecisionTurn>, intent: JsonObject, budget: Int,
        quiet: Boolean, reduced: Boolean, tokens: (JsonObject) -> Int,
    ): JsonObject? = if (budget <= 0) null else pack(turns, intent, quiet, reduced, tokens) { budget }?.request

    private fun pack(
        turns: List<DecisionTurn>, intent: JsonObject, quiet: Boolean, reduced: Boolean,
        tokens: (JsonObject) -> Int, selectBudget: (Int) -> Int,
    ): Window? {
        if (quiet || reduced || turns.isEmpty()) return null
        if (turns.any { it.text.isBlank() || it.role !in listOf("user", "assistant") ||
                it.seat != null && (it.role != "assistant" || it.seat !in 0 until SharedRoom.CAPACITY)
            }) return null
        val required = turns.indices.filter { turns[it].pinned || it == turns.lastIndex }
        val questions = buildJsonObject { put("intent", intent) }
        fun candidate(start: Int): JsonObject {
            val messages = buildJsonArray {
                fun append(i: Int) {
                    val turn = turns[i]
                    addJsonObject {
                        put("role", turn.role)
                        turn.seat?.let { put("seat", it) }
                        put("text", turn.text)
                    }
                }
                for (i in required) {
                    if (i >= start) break
                    append(i)
                }
                for (i in start..turns.lastIndex) append(i)
            }
            return buildJsonObject {
                putJsonObject("state") { put("turns", messages) }
                put("questions", questions)
            }
        }
        // 先看必需内容的开销，再按最近消息数倍增。长会话不必先分词整段历史。
        var best = candidate(turns.lastIndex)
        val minimum = tokens(best)
        val budget = selectBudget(minimum)
        if (minimum !in 1..budget) return null
        var fit = 1
        var upper = turns.size
        while (fit < upper) {
            val count = minOf(fit * 2, fit + (upper - fit + 1) / 2)
            val attempt = candidate(turns.size - count)
            if (tokens(attempt) in 1..budget) {
                best = attempt
                fit = count
            } else upper = count - 1
        }
        return Window(best, budget)
    }
}
