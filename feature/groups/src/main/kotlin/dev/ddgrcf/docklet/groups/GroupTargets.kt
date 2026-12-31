package dev.ddgrcf.docklet.groups

import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import java.util.Locale

data class GroupFileSuggestion(
    val relPath: String,
    val sizeBytes: Long = 0L,
)

internal sealed interface GroupExtraMention {
    val stableKey: String
    data class File(val file: GroupFileSuggestion) : GroupExtraMention {
        override val stableKey: String get() = "file:${file.relPath}"
    }
    data class ExternalAgent(val session: AgentGroupSession) : GroupExtraMention {
        override val stableKey: String get() = "ext:${session.session_id}"
    }
}

private val mention = Regex("""[@＠]([a-zA-Z0-9_-]*)""")
private val domain = Regex("""[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+""")
private val filePathAfterAt = Regex("""[^\s@＠]*/|[^\s@＠]+\.[A-Za-z0-9]{1,12}(?=[\s@＠,;:)）\]】。，！？、]|$)""")
private val fileSuffix = Regex("""/|\.[A-Za-z0-9]""")

internal data class MentionRange(val start: Int, val end: Int, val tool: String)

/** 起点和终点均使用输入框的 UTF-16 位置。发送和显示使用同一个解析器。 */
internal fun mentionRanges(
    text: String, aliases: Map<String, String>, members: Collection<String>,
): List<MentionRange> = buildList {
    var next = 0
    mention.findAll(text).forEach {
        val at = it.range.first
        // 中英文标点、中文正文、相邻点名都能直接接 @，跳过邮箱的本地部分。
        if (at != next && text[at] == '@' && domain.matchesAt(text, at + 1) &&
            text[at - 1].let { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_%+-" }) {
            return@forEach
        }
        val alias = aliases.keys.filter { name ->
            name.isNotBlank() && text.startsWith(name, at + 1, ignoreCase = true) &&
                text.getOrNull(at + 1 + name.length)?.let { c -> c in 'a'..'z' || c in 'A'..'Z' || c.isDigit() || c in "_-" } != true
        }.maxByOrNull { name -> name.length }
        val end = if (alias == null) it.range.last + 1 else at + 1 + alias.length
        val tool = alias?.let(aliases::get) ?: it.groupValues[1].lowercase()
        // @Pi/README.md 和 @Pi.kt 是文件。成员名后已有正文时，后面的路径不能吞掉点名。
        if ((tool !in members || fileSuffix.matchesAt(text, end)) && filePathAfterAt.matchesAt(text, at + 1)) {
            return@forEach
        }
        next = end
        add(MentionRange(at, end, tool))
    }
}

// 已选成员必须仍在群里。只有明确允许全群参与时，才将未知称呼留给模型理解。
internal fun groupTargets(text: String, selected: Set<String>, members: List<String>,
    aliases: Map<String, String> = emptyMap(), allowUnknown: Boolean = false): List<String>? {
    val targets = selected + mentionRanges(text, aliases, members).map { it.tool }.filter { !allowUnknown || it in members }
    return if (members.containsAll(targets)) members.filter { it in targets } else null
}

/** 只在光标所在的点名片段显示候选。保留前后正文，英文邮箱和已完整输入的名字不弹候选。 */
internal fun mentionQuery(text: String, cursor: Int, names: List<String>): IntRange? {
    if (cursor !in 1..text.length) return null
    val start = text.lastIndexOfAny(charArrayOf('@', '＠'), cursor - 1)
    if (start < 0 || cursor - start > 49) return null
    if (start > 0 && text[start] == '@' &&
        text[start - 1].let { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_%+-" }) return null
    if (cursor < text.length && text[cursor].let { it in 'a'..'z' || it in 'A'..'Z' || it.isDigit() || it in "_-" }) return null
    val query = text.substring(start + 1, cursor)
    if (query.isNotEmpty() && names.any { it.equals(query, true) }) return null
    return (start until cursor).takeIf { names.any { it.startsWith(query, ignoreCase = true) } }
}

/** 用于群聊中模糊匹配工作区文件与群外在线 Agent（允许路径分隔符与扩展名）。 */
internal fun groupMentionFragment(text: String, cursor: Int): IntRange? {
    if (cursor !in 1..text.length) return null
    val start = text.lastIndexOfAny(charArrayOf('@', '＠'), cursor - 1)
    if (start < 0 || cursor - start > 80) return null
    if (start > 0 && text[start] == '@' &&
        text[start - 1].let { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_%+-" }) return null
    val query = text.substring(start + 1, cursor)
    if (query.any { it.isWhitespace() }) return null
    return start until cursor
}

private fun groupFuzzyScore(primary: String, secondary: String, needle: String): Int {
    val p = primary.lowercase(Locale.ROOT)
    val s = secondary.lowercase(Locale.ROOT)
    return when {
        p.startsWith(needle) -> 0
        p.contains(needle) -> 1
        s.startsWith(needle) -> 2
        s.contains(needle) -> 3
        groupIsSubseq(p, needle) || groupIsSubseq(s, needle) -> 4
        else -> -1
    }
}

private fun groupIsSubseq(haystack: String, needle: String): Boolean {
    if (needle.isEmpty()) return true
    var j = 0
    for (i in haystack.indices) {
        if (haystack[i] == needle[j]) {
            j++
            if (j == needle.length) return true
        }
    }
    return false
}

/** 群聊扩展候选排序：工作区文件优先于群外在线 Agent；同一组内按模糊匹配相关度排序。 */
internal fun rankGroupExtraMentions(
    query: String,
    files: List<GroupFileSuggestion>,
    externalSessions: List<AgentGroupSession>,
    excludedSessionIds: Set<String> = emptySet(),
): List<GroupExtraMention> {
    val liveExternal = externalSessions.filter { it.session_id.isNotBlank() && it.session_id !in excludedSessionIds }
    val needle = query.trim().lowercase(Locale.ROOT)
    if (needle.isEmpty()) {
        val fileItems = files.take(6).map { GroupExtraMention.File(it) }
        val extItems = liveExternal.take(3).map { GroupExtraMention.ExternalAgent(it) }
        return fileItems + extItems
    }
    data class Scored(val tier: Int, val score: Int, val length: Int, val key: String, val item: GroupExtraMention)
    val hits = ArrayList<Scored>(files.size + liveExternal.size)
    for (file in files) {
        val base = file.relPath.substringAfterLast('/')
        val score = groupFuzzyScore(base, file.relPath, needle)
        if (score >= 0) {
            hits.add(Scored(0, score, file.relPath.length, file.relPath.lowercase(Locale.ROOT), GroupExtraMention.File(file)))
        }
    }
    for (session in liveExternal) {
        val title = session.title.ifBlank { agentName(session.tool) }
        val secondary = listOf(session.tool, session.cwd.substringAfterLast('/')).filter { it.isNotBlank() }.joinToString(" ")
        val score = groupFuzzyScore(title, secondary, needle)
        if (score >= 0) {
            hits.add(Scored(1, score, title.length, title.lowercase(Locale.ROOT), GroupExtraMention.ExternalAgent(session)))
        }
    }
    hits.sortWith(compareBy<Scored>({ it.tier }, { it.score }, { it.length }, { it.key }))
    return hits.map { it.item }
}
