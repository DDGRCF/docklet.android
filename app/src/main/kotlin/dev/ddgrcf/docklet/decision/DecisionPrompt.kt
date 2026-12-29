package dev.ddgrcf.docklet.decision

import dev.ddgrcf.docklet.motion.PixelStack
import kotlinx.serialization.json.*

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

internal const val DECISION_CONTEXT = 128

/** 模板与训练仓库 d3_prompt.py 的原始 Session 输入逐字对应。 */
internal class DecisionPrompt(questions: String, private val fits: (String) -> Boolean) {
    private val questions = Json.parseToJsonElement(questions).jsonObject
    // d3-dual-v1 固定词表中，每个动作和表现组合恰好编码为一个 token。
    private val actions = "abcdefghiklmnoprstuvwxyz"
    private val poses = "abcdefilmnops"
    private fun options(key: String) = questions.getValue(key).jsonObject.getValue("criteria").jsonObject.keys.toList()
    val labels = options("intent")
    val expressions = options("expression")

    init {
        require(labels.size == actions.length && labels.first() == "quiet")
        require(expressions.size == poses.length)
        require(expressions == listOf("none") + listOf("user", "self", "peer1", "peer2").flatMap { target ->
            listOf("soft", "normal", "strong").map { "${target}_$it" }
        })
    }

    private fun DecisionMember.compact() = "$agent/$character/$personality/$state"

    private fun state(input: DecisionInput) = buildString {
        append(input.scene).append("\nself=").append(input.self.compact())
        input.peers.forEachIndexed { i, member -> append("\npeer${i + 1}=").append(member.compact()) }
        for (turn in input.turns) {
            append('\n').append(turn.role).append('/').append(turn.agent)
            if (turn.audience.isNotEmpty()) append('@').append(turn.audience.joinToString(","))
            append('=').append(JsonPrimitive(turn.text))
        }
    }.replace("<|", "<¦")

    // 首标记由 LiteRT-LM 添加，末尾控制符不参与双头特征提取。
    fun render(input: DecisionInput): String {
        require(input.valid())
        return state(input) + "<|im_end|><|fim_pad|><|fim_prefix|>"
    }

    // 优先保留完整的新消息，单条超长时仅截取末尾。
    internal fun window(input: DecisionInput): DecisionInput {
        for (start in input.turns.indices) {
            val candidate = input.copy(turns = input.turns.drop(start))
            if (fits(state(candidate))) return candidate
        }
        val last = input.turns.last()
        val text = last.text
        var low = 0
        var high = text.codePointCount(0, text.length)
        fun tail(n: Int) = input.copy(turns = listOf(last.copy(
            text = text.substring(text.offsetByCodePoints(text.length, -n))
        )))
        while (low + 1 < high) {
            val mid = (low + high) / 2
            if (fits(state(tail(mid)))) low = mid else high = mid
        }
        return tail(low)
    }

    suspend fun select(input: DecisionInput, choose: suspend (String) -> String): DecisionChoice? {
        if (!input.valid()) return null
        val snapshot = window(input)
        if (!snapshot.valid()) return null
        val result = choose(render(snapshot))
        require(result.length == 2 && result[0] in actions && result[1] in poses) { "未知的 D3 双头决策码" }
        val action = labels[actions.indexOf(result[0])]
        if (action == "quiet") return DecisionChoice(action, null, 0f)
        val key = expressions[poses.indexOf(result[1])]
        val target = when (val seat = key.substringBefore('_')) {
            "user", "self" -> seat
            "peer1" -> snapshot.peers.getOrNull(0)?.agent
            "peer2" -> snapshot.peers.getOrNull(1)?.agent
            else -> null
        }
        val intensity = when {
            target == null -> 0f
            key.endsWith("_soft") -> 0.35f
            key.endsWith("_normal") -> 0.60f
            else -> 1f
        }
        return DecisionChoice(action, target, intensity)
    }
}
