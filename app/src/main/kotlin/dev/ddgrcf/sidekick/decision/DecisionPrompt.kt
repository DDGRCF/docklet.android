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
                    put("text", plain(turn.text))
                    putJsonArray("audience") { turn.audience.forEach { add(it) } }
                }
            }
        }
        return "<|im_start|>user\n" + json.encodeToString(JsonElement.serializer(), state)
    }

    private fun plain(text: String) = text.replace("<|", "<\u200b|")
        .replace("<think>", "<\u200bthink>").replace("</think>", "<\u200b/think>")
        .replace("<image>", "<\u200bimage>")

    // Session 自动加 BOS。最后一枚标记只在 decode 选择 24 或 13 个候选项。
    fun render(input: DecisionInput, question: String): String {
        require(input.valid())
        return prefix(input) + when (question) {
            "intent" -> intent.suffix + "<|fim_pre|>"
            "expression" -> expression.suffix + "<|fim_mid|>"
            else -> error("未知的伙伴问题")
        }
    }

    // LiteRT-LM 0.21 的 Kotlin Session 不提供分词计数。对固定题面和 JSON 结构留出
    // 空间，正文按转义后的 UTF-8 字节保守计数，超长先删最旧的消息。两题共用同一窗口。
    internal fun window(input: DecisionInput): DecisionInput {
        fun size(text: String) = JsonPrimitive(plain(text)).toString().encodeToByteArray().size - 2
        var left = 1024 - 400 - 55 * input.peers.size
        val kept = mutableListOf<DecisionTurn>()
        for (turn in input.turns.asReversed()) {
            left -= 48 + 9 * turn.audience.size
            val cost = size(turn.text)
            if (cost <= left) {
                kept.add(turn)
                left -= cost
            } else {
                if (kept.isEmpty()) {
                    // 按 Unicode 码点截取，保留最后一句的尾部。
                    val text = turn.text
                    var start = text.length
                    while (start > 0) {
                        val prev = text.offsetByCodePoints(start, -1)
                        left -= size(text.substring(prev, start))
                        if (left < 16) break
                        start = prev
                    }
                    kept.add(turn.copy(text = text.substring(start)))
                }
                break
            }
        }
        return input.copy(turns = kept.asReversed())
    }

    suspend fun select(input: DecisionInput, choose: suspend (String) -> String): DecisionChoice? {
        if (!input.valid()) return null
        val snapshot = window(input)
        if (!snapshot.valid()) return null
        suspend fun ask(question: String, options: List<String>): String {
            val answer = choose(render(snapshot, question)).single()
            return requireNotNull(options.getOrNull(answer - 'A')) { "未知的 D1 决策码" }
        }
        val action = ask("intent", labels)
        if (action == "quiet") return DecisionChoice(action, null, 0f)
        val key = ask("expression", expressions)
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
