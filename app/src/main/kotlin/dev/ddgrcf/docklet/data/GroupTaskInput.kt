package dev.ddgrcf.docklet.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/** 群任务在普通会话中的可见内容。只用于显示，原始输入和工作会话的消息编号保持不变。 */
data class GroupTaskInput(
    val member: String,
    val role: String,
    val question: String,
    val files: List<String>,
    val followUp: Boolean,
    val replies: List<Reply>,
    val missing: List<String> = emptyList(),
    val canStaySilent: Boolean = followUp,
    val canDeclare: Boolean = false,
    val history: Lookup? = null,
    val groupRoles: List<Reply> = emptyList(),
) {
    enum class Lookup { Found, Empty, Failed, Records, Guide, Correction }
    data class Reply(val author: String, val text: String)

    val body: String get() = (listOf(question) + files).filter { it.isNotBlank() }.joinToString("\n")
        .ifBlank { (groupRoles + replies).joinToString("\n") { "${it.author} · ${it.text}" } }
}

/** 只折叠有专用说明、已知字段和有效公开消息编号的补读结果。 */
private fun historyResult(payload: JsonObject): GroupTaskInput? {
    if (payload.size != 1) return null
    val result = payload["group_history_result"] as? JsonObject ?: return null
    val rows = when {
        result.keys == setOf("message") -> listOf(result["message"])
        result.keys == setOf("error") && result.string("error") != null -> emptyList()
        result.keys.all { it == "messages" || it == "next_before" } -> result["messages"] as? JsonArray ?: return null
        else -> return null
    }
    if (rows.size > 8) return null
    var records = false
    val replies = rows.map {
        val post = it as? JsonObject ?: return null
        val seq = post.number("seq")?.takeIf { it > 0 } ?: return null
        val topic = post.number("topic") ?: return null
        val author = post.string("author") ?: return null
        val text = post.string("text") ?: return null
        when (post.string("kind")) {
            "question" -> if (author !in listOf("human", "schedule") || topic != seq) return null
            "answer", "reply" -> if (author !in groupTools || topic !in 1 until seq) return null
            "summary" -> if (author != "system" || topic !in 1..seq) return null
            in recordKinds -> {
                // 记忆编号独立于帖子。保留查阅状态，避免将个人笔记和计划原文带入消息或搜索。
                if (author !in groupTools && author != "human") return null
                records = true
            }
            else -> return null
        }
        val name = if (author in groupTools) "#$seq · ${author.replaceFirstChar { c -> c.uppercase() }}" else "#$seq"
        GroupTaskInput.Reply(name, text)
    }
    val state = when {
        "error" in result -> GroupTaskInput.Lookup.Failed
        records -> GroupTaskInput.Lookup.Records
        replies.isEmpty() -> GroupTaskInput.Lookup.Empty
        else -> GroupTaskInput.Lookup.Found
    }
    return GroupTaskInput("", "", "", emptyList(), true, if (records) emptyList() else replies, history = state)
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.number(key: String) = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull

private val groupTools = setOf("codex", "pi", "claude")
private val taskFields = setOf("self", "name", "role", "peers", "stage", "turn", "human_question", "flow",
    "public_history", "missing_responses", "older_messages_omitted", "scheduled", "stop_when", "checkpoint",
    "memory", "forget_memory")
private val questionFields = setOf("author", "text", "seq", "mentions", "attachments", "continues_topic")
private val recordKinds = setOf("fact", "decision", "task", "experience", "role", "personal", "plan", "reminder", "rule")
private val roomId = Regex("[A-Za-z0-9_-]{12}")

private fun JsonObject.sameTurn(topic: Long): Boolean {
    val id = string("turn") ?: return false
    return id.endsWith("-$topic") && roomId.matches(id.substringBeforeLast('-'))
}

private fun JsonObject.history(): JsonArray? =
    if ("public_history" !in this) JsonArray(emptyList()) else this["public_history"] as? JsonArray

/** 唤醒只引用同题公开回复或自己的任务。检查首项及合并进来的同级通知。 */
private fun validFlow(flow: JsonObject, self: String, history: JsonArray): Boolean {
    val also = if ("also" in flow) flow["also"] as? JsonArray ?: return false else emptyList()
    return (listOf(flow) + also).all { value ->
        val event = value as? JsonObject ?: return false
        val fields = if (event === flow) event.keys - "also" else event.keys
        val peer = event.string("from")
        when (event.string("op")) {
            "steps" -> {
                val left = event["left"] as? JsonArray ?: return false
                fields == setOf("op", "done", "left") && (event.number("done") ?: -1) >= 0 &&
                    left.isNotEmpty() && left.all { it is JsonPrimitive && it.isString && it.content.isNotBlank() }
            }
            "claim" -> fields == setOf("op", "from", "task") && peer == self && !event.string("task").isNullOrBlank()
            "review", "revise", "handoff", "ready" -> fields == setOf("op", "from", "seq") && history.any {
                it is JsonObject && it.string("author") == peer && it.number("seq") == event.number("seq")
            }
            else -> false
        }
    }
}

/** 改分工可单独送达，也可和新进展一起送达。只折叠已知的群数据结构。 */
private fun followUp(preamble: String, payload: JsonObject): GroupTaskInput? {
    val self = payload.string("self")?.takeIf { it in groupTools } ?: return null
    val names = payload["names"] as? JsonObject
    fun display(tool: String) = names?.string(tool)?.takeIf { it.isNotBlank() } ?: tool.replaceFirstChar { it.uppercase() }
    val roles = if ("group_roles" in payload) {
        if (!preamble.startsWith("接续本轮群聊。用户调整了群内分工。")) return null
        val current = payload["group_roles"] as? JsonObject ?: return null
        if (current.size !in 2..3 || self !in current || !groupTools.containsAll(current.keys)) return null
        current.keys.map { tool ->
            val role = current.string(tool)?.takeIf { it.toByteArray().size <= 512 && it.none(Char::isISOControl) }
                ?: return null
            GroupTaskInput.Reply(display(tool), role)
        }
    } else emptyList()
    if (roles.isNotEmpty() && payload.keys == setOf("self", "group_roles")) {
        return GroupTaskInput(display(self), "", "", emptyList(), true, emptyList(), groupRoles = roles)
    }
    if (payload.string("stage") != "followup") return null
    if (payload.keys.any { it !in setOf("self", "stage", "turn", "topic", "names", "group_roles",
            "public_history", "missing_responses", "older_messages_omitted", "flow") }) return null
    val topic = payload.number("topic")?.takeIf { it > 0 } ?: return null
    if (!payload.sameTurn(topic)) return null
    val history = payload.history() ?: return null
    var last = topic
    val replies = history.map {
        val post = it as? JsonObject ?: return null
        val author = post.string("author")?.takeIf { it != self && it in groupTools } ?: return null
        val seq = post.number("seq") ?: return null
        if (seq <= last || post.number("topic") != topic || post.string("kind") !in listOf("answer", "reply")) return null
        last = seq
        GroupTaskInput.Reply(display(author), post.string("text")?.takeIf { it.isNotBlank() } ?: return null)
    }
    val missing = (payload["missing_responses"] as? JsonArray).orEmpty().map {
        val tool = (it as? JsonPrimitive)?.content?.takeIf { id -> id != self && id in groupTools } ?: return null
        display(tool)
    }
    if ("flow" in payload) {
        val flow = payload["flow"] as? JsonObject ?: return null
        if (!validFlow(flow, self, history)) return null
    } else if (replies.isEmpty() && missing.isEmpty() && roles.isEmpty()) return null
    return GroupTaskInput(display(self), "", "", emptyList(), true, replies, missing, groupRoles = roles)
}

/** 识别工作会话中的群任务和补读结果。先核对专用开头和完整结构，无法确认时照常展示原文。 */
internal fun groupTaskInput(raw: String): GroupTaskInput? {
    val text = raw.trim()
    if (text.length > 256 * 1024) return null
    if (text.startsWith("接续本轮群聊。协作格式未通过。") && '\n' !in text && "\"group_flow\"" in text &&
        text.endsWith("勿加其他操作。")) {
        return GroupTaskInput("", "", "", emptyList(), true, emptyList(), history = GroupTaskInput.Lookup.Correction)
    }
    if (text.startsWith("群操作格式。首行单行 JSON，") && "\n{\"group_actions\":[" in text &&
        "\"group_history\":" in text && text.lineSequence().last().startsWith("当前时间 ") && text.endsWith("Z。")) {
        return GroupTaskInput("", "", "", emptyList(), true, emptyList(), history = GroupTaskInput.Lookup.Guide)
    }
    val update = text.startsWith("接续本轮群聊。")
    if (!update && !text.startsWith("你在自己的工作会话中参与群聊。")) return null
    val delimiter = text.indexOf("\n{")
    if (delimiter !in 1..8192) return null
    val preamble = text.substring(0, delimiter)
    if (update) {
        val json = text.substring(delimiter + 1)
        if ('\n' in json) return null
        val payload = parseJsonObject(json) ?: return null
        if (preamble.startsWith("接续本轮群聊。以下是你查的旧群消息，")) return historyResult(payload)
        return followUp(preamble, payload)
    }
    // 首次和后续派发共用标识。提示可以精简，按真实字段和题号确认来源。
    val lines = text.substring(delimiter + 1).split('\n', limit = 3)
    if (lines.size > 2) return null
    if (lines.size == 2) {
        val inputs = parseJsonObject(lines.last()) ?: return null
        if (inputs.size != 1 || inputs["attachment_inputs"] !is JsonArray) return null
    }
    val payload = parseJsonObject(lines.first()) ?: return null
    if (!taskFields.containsAll(payload.keys)) return null
    val self = payload.string("self")?.takeIf { it in groupTools } ?: return null
    val peers = payload["peers"] as? JsonObject ?: return null
    if (peers.size !in 1..2 || self in peers || !groupTools.containsAll(peers.keys)) return null
    val byTool = peers.mapValues { (_, value) ->
        val profile = value as? JsonObject ?: return null
        if (profile.keys.any { it !in setOf("name", "role") || profile.string(it) == null }) return null
        profile
    } + (self to payload)
    if (listOf("name", "role").any { it in payload && payload.string(it) == null }) return null
    val followUp = when (payload.string("stage")) {
        "answer" -> false
        "followup" -> true
        else -> return null
    }
    val question = payload["human_question"] as? JsonObject ?: return null
    if (!questionFields.containsAll(question.keys)) return null
    val seq = question.number("seq") ?: return null
    val author = if ((payload.number("scheduled") ?: 0L) > 0L) "schedule" else "human"
    if (seq <= 0 || !payload.sameTurn(seq) || question.string("author") != author) return null
    val body = question.string("text") ?: return null
    val files = if ("attachments" !in question) emptyList() else (question["attachments"] as? JsonArray)?.map {
        (it as? JsonObject)?.string("name")?.takeIf { name -> name.isNotBlank() } ?: return null
    } ?: return null
    if (body.isBlank() && files.isEmpty()) return null
    fun display(tool: String): String = byTool[tool]?.string("name")?.takeIf { it.isNotBlank() }
        ?: tool.replaceFirstChar { it.uppercase() }
    val history = payload.history() ?: return null
    val replies = if (!followUp) emptyList() else history.mapNotNull {
        val post = it as? JsonObject ?: return@mapNotNull null
        val author = post.string("author") ?: return@mapNotNull null
        if (author !in peers || post.number("topic") != seq ||
            post.string("kind") !in listOf("answer", "reply")) return@mapNotNull null
        val reply = post.string("text")?.takeIf { r -> r.isNotBlank() } ?: return@mapNotNull null
        GroupTaskInput.Reply(display(author), reply)
    }.takeLast(4)
    val missing = (payload["missing_responses"] as? JsonArray).orEmpty().mapNotNull {
        (it as? JsonPrimitive)?.content?.takeIf { id -> id in peers }?.let(::display)
    }
    // 协作格式只在会话首次参与或压缩后发送。之后的用户新问题仍可指定名字和职责。
    return GroupTaskInput(display(self), byTool[self]?.string("role").orEmpty(), body, files, followUp, replies,
        missing, canStaySilent = followUp || "NO_REPLY" in preamble, canDeclare = !followUp && author == "human")
}

/** 只在确认过群任务的答复里折叠专用首行。保留工具步骤、正文和普通对话里的示例。 */
internal fun GroupTaskInput.publicReply(raw: String, continued: Boolean = false): String {
    fun silent(value: String) = canStaySilent && (value == "NO_REPLY" || value == "NO_REPLY_END")
    if (!continued && silent(raw)) return ""
    if (raw.length <= 4096 && "\"group_history\"" in raw) {
        val text = raw.trim().removeSurrounding("```json", "```").removeSurrounding("```").trim()
        val request = parseJsonObject(text)
        if (request?.size == 1 && request["group_history"] is JsonObject) return ""
    }
    if (!raw.startsWith('{')) return raw
    val first = raw.substringBefore('\n')
    if (first.length !in 1..16384) return raw
    val body = raw.substringAfter('\n', "").trim()
    val header = parseJsonObject(first)
    if (header != null && header.controlHeader()) return if (silent(body)) "" else body
    if (!canDeclare) return raw
    // 模型偶尔只写出半行资料。和 Bridge 一样仅处理保留的首行，其余正文照原样保留。
    val afterBrace = first.drop(1).trimStart()
    if (!afterBrace.startsWith("\"group_self\"") ||
        !afterBrace.removePrefix("\"group_self\"").trimStart().startsWith(':')) return raw
    if (body.isNotEmpty() || continued) return if (silent(body)) "" else body
    if (header?.size != 1) return raw
    val declaration = header["group_self"] as? JsonObject ?: return raw
    if (declaration.isEmpty() || declaration.keys.any { field ->
            val value = declaration.string(field)
            field !in setOf("name", "role") || value.isNullOrBlank() || value !in question
        }) return raw
    return listOfNotNull(declaration.string("name"), declaration.string("role")).joinToString(" · ")
}

/** 只认群操作的首行对象。正文、示例和附加字段保留。 */
private fun JsonObject.controlHeader(): Boolean = when (string("group_flow")) {
    "done" -> size == 1
    "blocked" -> size == 1 || (size == 2 && (number("done") ?: -1) >= 0)
    "claim" -> size == 2 && !string("task").isNullOrBlank()
    "wait", "request_review", "handoff", "revise" -> size == 2 && string("target") in groupTools
    "steps" -> size > 1 && keys.all { it == "group_flow" || it == "items" || it == "done" } &&
        ("done" !in this || (number("done") ?: -1) >= 0) &&
        ("items" !in this || get("items") is JsonArray)
    null -> size == 1 && (get("group_help") == JsonPrimitive(true) ||
        (get("group_actions") as? JsonArray)?.all { it is JsonObject && it.string("op") != null } == true)
    else -> false
}
