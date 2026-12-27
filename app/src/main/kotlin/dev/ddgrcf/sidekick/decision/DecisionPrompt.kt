package dev.ddgrcf.sidekick.decision

import dev.ddgrcf.sidekick.motion.PixelStack

/** agent 固定为工具名，character 为在册形象。此处不接收昵称、个签或工作站和会话编号。 */
internal data class DecisionMember(
    val agent: String,
    val character: String,
    val personality: String,
    val state: String,
)

internal data class DecisionTurn(
    val role: String,
    val agent: String,
    val text: String,
    val audience: List<String> = emptyList(),
)

internal data class DecisionInput(
    val scene: String,
    val self: DecisionMember,
    val peers: List<DecisionMember>,
    val turns: List<DecisionTurn>,
) {
    /** 逐次校验按当前成员投影的身份，切换成员后的过期请求不交给模型。 */
    fun valid(): Boolean {
        if (scene != "direct" && scene != "group" || (scene == "direct") != peers.isEmpty()) return false
        if (peers.size > 2 || turns.size !in 1..8) return false
        val agents = if (scene == "direct") directAgents else groupAgents
        val roles = mutableMapOf("user" to "user")
        for (member in listOf(self) + peers) {
            if (member.agent !in agents || member.agent in roles ||
                PixelStack.characters.none { it.id == member.character } ||
                member.personality !in personalities || member.state !in states) return false
            roles[member.agent] = if (member === self) "assistant" else "peer"
        }
        return turns.all { turn ->
            turn.role == roles[turn.agent] && turn.text.isNotBlank() &&
                turn.audience.all { it in roles } && turn.audience.distinct().size == turn.audience.size
        }
    }

    private companion object {
        val groupAgents = setOf("codex", "claude", "pi")
        val directAgents = groupAgents + setOf("omp", "devin", "opencode", "grok", "agy")
        val personalities = setOf("calm", "curious", "energetic", "social")
        val states = setOf("idle", "working")
    }
}

internal data class DecisionChoice(val intent: String, val target: String?, val intensity: Float)

/** 与 training/companion/lite_social.py 的特征顺序、哈希及字表逐项对应。 */
internal object DecisionPrompt {
    val labels = listOf(
        "quiet", "listen", "ack", "clarify", "ponder", "search", "insight", "doubt",
        "caution", "wait", "apology", "comfort", "encourage", "retry", "relief", "celebrate",
        "thanks", "welcome", "rest", "refocus", "play", "challenge", "invite", "share",
    )

    fun render(input: DecisionInput): String = buildString {
        require(input.valid())
        val seats = mutableMapOf("user" to "user", input.self.agent to "self")
        input.peers.forEachIndexed { i, member -> seats[member.agent] = "peer${i + 1}" }
        fun feature(key: String, count: Int = 1) {
            val bucket = (key.hashCode() * 0x9e3779b1.toInt()) ushr 17
            repeat(count) { if (length < 1018) append((0x3400 + bucket).toChar()) }
        }
        feature(input.scene)
        feature(input.self.personality)
        feature(input.self.state)
        for ((i, turn) in input.turns.asReversed().withIndex()) {
            val prefix = minOf(2, i).toString()
            feature(prefix + seats.getValue(turn.agent), if (i == 0) 3 else 1)
            turn.audience.forEach { feature("$prefix@" + seats.getValue(it), 3) }
            val text = "^" + turn.text.filterNot { it.isSurrogate() }.takeLast(128) + "$"
            for (end in 1..text.length) {
                for (n in 1..minOf(end, if (i == 0) 3 else 2)) {
                    feature(prefix + text.substring(end - n, end), if (i == 0) 2 else 1)
                }
            }
            if (length >= 1018) break
        }
        append('\ue000')
    }

    fun decode(input: DecisionInput, output: String): DecisionChoice {
        val code = output.single().code - 0xe001
        require(code in 0 until labels.size * 12)
        val action = labels[code / 12]
        if (action == "quiet") return DecisionChoice(action, null, 0f)
        val target = when (val seat = code % 12 / 3) {
            0 -> "user"
            1 -> "self"
            else -> input.peers.getOrNull(seat - 2)?.agent
        }
        return DecisionChoice(action, target, if (target == null) 0f else listOf(0.35f, 0.60f, 1f)[code % 3])
    }
}
