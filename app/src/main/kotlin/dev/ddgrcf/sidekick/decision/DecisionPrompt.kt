package dev.ddgrcf.sidekick.decision

import dev.ddgrcf.sidekick.motion.PixelStack
import kotlinx.serialization.ExperimentalSerializationApi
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

/** 两道独立的 System One 单选题，共用同一份成员顺序和上下文。 */
@OptIn(ExperimentalSerializationApi::class)
internal class DecisionPrompt(questions: String) {
    private val json = Json { prettyPrint = true; prettyPrintIndent = "  " }
    private val questions = json.parseToJsonElement(questions).jsonObject
    private val intent = Question(this.questions.getValue("intent").jsonObject)
    private val expression = Question(this.questions.getValue("expression").jsonObject)
    val labels = intent.labels
    val expressions = expression.labels

    init {
        require(labels.size == 24 && labels.first() == "quiet")
        require(expressions == listOf("none") + listOf("user", "self", "peer1", "peer2").flatMap { target ->
            listOf("soft", "normal", "strong").map { "${target}_$it" }
        })
    }

    private class Question(data: JsonObject) {
        private val options = data.getValue("criteria").jsonObject
        val labels = options.keys.toList()
        val suffix = buildString {
            require(data.getValue("type").jsonPrimitive.content == "choice")
            append("\n\n\nQUESTION:\n")
            append(data.getValue("instructions").jsonPrimitive.content)
            append("\n\nOptions:\n")
            options.values.forEachIndexed { index, value ->
                append('A' + index).append(' ').append(value.jsonPrimitive.content).append('\n')
            }
            append("\nReply with the option code only.<|im_end|>\n<|im_start|>assistant\n<think></think>")
        }
    }

    private fun DecisionMember.asJson() = buildJsonObject {
        put("agent", agent)
        put("character", character)
        put("personality", personality)
        put("state", state)
    }

    /** 字段顺序与 social_contract.py 一致，公开正文中的控制标记仅作为普通文字。 */
    private fun prefix(input: DecisionInput): String {
        val state = buildJsonObject {
            put("scene", input.scene)
            put("self", input.self.asJson())
            putJsonArray("peers") { input.peers.forEach { add(it.asJson()) } }
            putJsonArray("turns") {
                for (turn in input.turns) addJsonObject {
                    put("role", turn.role)
                    put("agent", turn.agent)
                    put("text", turn.text.replace("<|", "<\u200b|")
                        .replace("<think>", "<\u200bthink>").replace("</think>", "<\u200b/think>"))
                    putJsonArray("audience") { turn.audience.forEach { add(it) } }
                }
            }
        }
        return "<|startoftext|><|im_start|>user\n" + json.encodeToString(JsonElement.serializer(), state)
    }

    fun render(input: DecisionInput, question: String): ByteArray {
        require(input.valid())
        val suffix = when (question) {
            "intent" -> intent.suffix
            "expression" -> expression.suffix
            else -> error("未知的伙伴问题")
        }
        return (prefix(input) + suffix).encodeToByteArray()
    }

    /** 先判断意图。静默只运行一次。超长仅按整条移除最早的消息，同时保留最后一句和所有选项。 */
    fun select(input: DecisionInput, choose: (ByteArray, Int) -> Int): DecisionChoice? {
        if (!input.valid()) return null
        for (first in input.turns.indices) {
            val snapshot = input.copy(turns = input.turns.drop(first))
            val state = prefix(snapshot)
            val code = choose((state + intent.suffix).encodeToByteArray(), labels.size)
            if (code == -2) continue
            val action = labels.getOrNull(code) ?: error("意图推理失败")
            if (action == "quiet") return DecisionChoice(action, null, 0f)
            val pose = choose((state + expression.suffix).encodeToByteArray(), expressions.size)
            if (pose == -2) continue
            val key = expressions.getOrNull(pose) ?: error("目标推理失败")
            val target = when (val seat = key.substringBefore('_')) {
                "user", "self" -> seat
                "peer1" -> input.peers.getOrNull(0)?.agent
                "peer2" -> input.peers.getOrNull(1)?.agent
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
        return null
    }
}

internal object NativeDecision {
    external fun open(model: String): Long
    external fun questions(handle: Long): ByteArray?
    external fun choose(handle: Long, input: ByteArray, count: Int): Int
    external fun close(handle: Long)
}
