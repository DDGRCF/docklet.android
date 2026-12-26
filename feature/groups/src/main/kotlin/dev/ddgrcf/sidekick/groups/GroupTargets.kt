package dev.ddgrcf.sidekick.groups

private val mention = Regex("""[@＠]([a-zA-Z0-9_-]*)""")
private val domain = Regex("""[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+""")

internal data class MentionRange(val start: Int, val end: Int, val tool: String)

/** 起点和终点均使用输入框的 UTF-16 位置。发送和显示使用同一个解析器。 */
internal fun mentionRanges(text: String, aliases: Map<String, String>): List<MentionRange> = buildList {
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
        next = if (alias == null) it.range.last + 1 else at + 1 + alias.length
        add(MentionRange(at, next, aliases[alias] ?: it.groupValues[1].lowercase()))
    }
}

// 已选成员必须仍在群里。只有明确允许全群参与时，才将未知称呼留给模型理解。
internal fun groupTargets(text: String, selected: Set<String>, members: List<String>,
    aliases: Map<String, String> = emptyMap(), allowUnknown: Boolean = false): List<String>? {
    val targets = selected + mentionRanges(text, aliases).map { it.tool }.filter { !allowUnknown || it in members }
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
