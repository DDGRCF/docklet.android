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
    val review: Boolean,
    val replies: List<Reply>,
    val missing: List<String> = emptyList(),
    val canStaySilent: Boolean = review,
    val canDeclare: Boolean = false,
    val awaitingDelivery: Boolean = false,
    val history: Lookup? = null,
    val groupRoles: List<Reply> = emptyList(),
) {
    enum class Lookup { Found, Empty, Failed }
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
    val replies = rows.map {
        val post = it as? JsonObject ?: return null
        val seq = post.number("seq")?.takeIf { it > 0 } ?: return null
        if (post.number("topic")?.let { it in 1..seq } != true) return null
        val author = post.string("author") ?: return null
        when (post.string("kind")) {
            "question" -> if (author != "human") return null
            "answer", "review", "summary" -> if (author !in groupTools && author != "summary") return null
            else -> return null
        }
        val name = if (author == "human") "#$seq" else "#$seq · ${author.replaceFirstChar { c -> c.uppercase() }}"
        GroupTaskInput.Reply(name, post.string("text") ?: return null)
    }
    val state = when {
        "error" in result -> GroupTaskInput.Lookup.Failed
        replies.isEmpty() -> GroupTaskInput.Lookup.Empty
        else -> GroupTaskInput.Lookup.Found
    }
    return GroupTaskInput("", "", "", emptyList(), true, replies, history = state)
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.number(key: String) = (get(key) as? JsonPrimitive)?.longOrNull

private val groupTools = setOf("codex", "pi", "claude")
private val requestId = Regex("[A-Za-z0-9_-]{12,64}")

/** 改分工可单独送达，也可和新进展一起送达。只折叠已知的群数据结构。 */
private fun followUp(preamble: String, payload: JsonObject): GroupTaskInput? {
    if ("NO_REPLY" !in preamble) return null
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
    if (payload.string("stage") != "review") return null
    if (payload.keys.any { it !in setOf("self", "stage", "turn", "topic", "names", "group_roles",
            "public_history", "missing_responses", "older_messages_omitted", "awaiting_delivery") }) return null
    val topic = payload.number("topic")?.takeIf { it > 0 } ?: return null
    if (!requestId.matches(payload.string("turn").orEmpty())) return null
    val history = payload["public_history"] as? JsonArray ?: return null
    var last = topic
    val replies = history.map {
        val post = it as? JsonObject ?: return null
        val author = post.string("author")?.takeIf { it != self && it in groupTools } ?: return null
        val seq = post.number("seq") ?: return null
        if (seq <= last || post.number("topic") != topic || post.string("kind") !in listOf("answer", "review")) return null
        last = seq
        GroupTaskInput.Reply(display(author), post.string("text")?.takeIf { it.isNotBlank() } ?: return null)
    }
    val missing = (payload["missing_responses"] as? JsonArray).orEmpty().map {
        val tool = (it as? JsonPrimitive)?.content?.takeIf { id -> id != self && id in groupTools } ?: return null
        display(tool)
    }
    val pending = payload["awaiting_delivery"] == JsonPrimitive(true)
    if (pending != (replies.isEmpty() && missing.isEmpty() && roles.isEmpty())) return null
    return GroupTaskInput(display(self), "", "", emptyList(), true, replies, missing, awaitingDelivery = pending, groupRoles = roles)
}

/** 识别工作会话中的群任务和补读结果。先核对专用开头和完整结构，无法确认时照常展示原文。 */
internal fun groupTaskInput(raw: String): GroupTaskInput? {
    val text = raw.trim()
    val update = text.startsWith("接续本轮群聊。")
    if (text.length > 256 * 1024 || (!update && !text.startsWith("你在自己的工作会话中参与群聊。"))) return null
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
    if ("human_question" !in preamble || "public_history" !in preamble || "member_profiles" !in preamble) return null
    val lines = text.substring(delimiter + 1).split('\n', limit = 3)
    if (lines.size > 2) return null
    if (lines.size == 2) {
        val inputs = parseJsonObject(lines.last()) ?: return null
        if (inputs.size != 1 || inputs["attachment_inputs"] !is JsonArray) return null
    }
    val payload = parseJsonObject(lines.first()) ?: return null
    val members = (payload["members"] as? JsonArray)?.map { (it as? JsonPrimitive)?.content ?: return null } ?: return null
    if (members.size !in 2..3 || !members.all { it in groupTools } ||
        members.distinct().size != members.size) return null
    val self = payload.string("self")?.takeIf { it in members } ?: return null
    val review = when (payload.string("stage")) {
        "answer" -> false
        "review" -> true
        else -> return null
    }
    val question = payload["human_question"] as? JsonObject ?: return null
    val seq = question.number("seq") ?: return null
    val author = if ((payload.number("scheduled") ?: 0L) > 0L) "schedule" else "human"
    if (seq <= 0 || question.number("topic") != seq || question.string("author") != author ||
        question.string("kind") != "question") return null
    val body = question.string("text") ?: return null
    val files = (question["attachments"] as? JsonArray)?.map {
        (it as? JsonObject)?.string("name")?.takeIf { name -> name.isNotBlank() } ?: return null
    } ?: return null
    if (body.isBlank() && files.isEmpty()) return null
    val profiles = payload["member_profiles"] as? JsonArray ?: return null
    val byTool = profiles.filterIsInstance<JsonObject>().associateBy { it.string("member") }
    fun display(tool: String): String = byTool[tool]?.string("name")?.takeIf { it.isNotBlank() }
        ?: tool.replaceFirstChar { it.uppercase() }
    val history = payload["public_history"] as? JsonArray ?: return null
    val replies = if (!review) emptyList() else history.mapNotNull {
        val post = it as? JsonObject ?: return@mapNotNull null
        val author = post.string("author") ?: return@mapNotNull null
        if (author == self || author !in members || post.number("topic") != seq ||
            post.string("kind") !in listOf("answer", "review")) return@mapNotNull null
        val reply = post.string("text")?.takeIf { r -> r.isNotBlank() } ?: return@mapNotNull null
        GroupTaskInput.Reply(display(author), reply)
    }.takeLast(4)
    val missing = (payload["missing_responses"] as? JsonArray).orEmpty().mapNotNull {
        (it as? JsonPrimitive)?.content?.takeIf { id -> id != self && id in members }?.let(::display)
    }
    return GroupTaskInput(display(self), byTool[self]?.string("role").orEmpty(), body, files, review, replies,
        missing, canStaySilent = review || "NO_REPLY" in preamble, canDeclare = "group_self" in preamble)
}

/** 只在确认过群任务的答复里折叠专用首行。保留工具步骤、正文和普通对话里的示例。 */
internal fun GroupTaskInput.publicReply(raw: String): String {
    fun silent(value: String) = canStaySilent && (value == "NO_REPLY" || value == "NO_REPLY_END")
    if (silent(raw)) return ""
    if (raw.length <= 4096 && "\"group_history\"" in raw) {
        val text = raw.trim().removeSurrounding("```json", "```").removeSurrounding("```").trim()
        val request = parseJsonObject(text)
        if (request?.size == 1 && request["group_history"] is JsonObject) return ""
    }
    if (!canDeclare || !raw.startsWith('{')) return raw
    val first = raw.substringBefore('\n')
    if (first.length !in 1..4096) return raw
    // 模型偶尔只写出半行资料。和 Bridge 一样仅处理保留的首行，其余正文照原样保留。
    val afterBrace = first.drop(1).trimStart()
    if (!afterBrace.startsWith("\"group_self\"") ||
        !afterBrace.removePrefix("\"group_self\"").trimStart().startsWith(':')) return raw
    val body = raw.substringAfter('\n', "").trim()
    if (body.isNotEmpty()) return if (silent(body)) "" else body
    val header = parseJsonObject(first)?.takeIf { it.size == 1 } ?: return raw
    val declaration = header["group_self"] as? JsonObject ?: return raw
    if (declaration.isEmpty() || declaration.keys.any { field ->
            val value = declaration.string(field)
            field !in setOf("name", "role") || value.isNullOrBlank() || value !in question
        }) return raw
    return listOfNotNull(declaration.string("name"), declaration.string("role")).joinToString(" · ")
}
